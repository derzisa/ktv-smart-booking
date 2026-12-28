package com.ktv.transaction.booking.seat;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.order.entity.OrderDO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * LuaSeatStrategy 单元测试：占位/冲突/释放/转正、Redis 降级、
 * confirm 失败兜底（三个硬坑：冲突不被降级 catch 吞、confirm 不在 release catch 内、
 * confirm/addSeat 双失败仍返回订单且不 release）。
 */
@DisplayName("LuaSeatStrategy.executeCreate 与异步生命周期")
class LuaSeatStrategyTest {

    private static final Long ROOM_ID = 11L;
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 18, 20, 0);
    private static final LocalDateTime END = LocalDateTime.of(2026, 12, 18, 22, 0);

    private SeatOps ops;
    private RedisSeatDao syncService;
    private ObjectProvider<SeatOps> provider;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ops = mock(SeatOps.class);
        syncService = mock(RedisSeatDao.class);
        provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(ops);
    }

    private SeatStrategy strategy() {
        return new LuaSeatStrategy(provider, syncService, 30L, 60L);
    }

    private static BookingDO booking() {
        return BookingDO.builder()
                .id(1001L)
                .roomId(ROOM_ID)
                .startTime(START)
                .endTime(END)
                .expiresAt(LocalDateTime.now().plusMinutes(15))
                .bookingStatus("PENDING_PAYMENT")
                .build();
    }

    private static OrderDO order() {
        OrderDO order = new OrderDO();
        order.setId(88L);
        order.setOrderNo("ORD88");
        return order;
    }

    @Test
    @DisplayName("lua 占位成功：执行 next 后 confirmHold 转正，不调 addSeat/releaseHold")
    void luaHoldThenNextThenConfirm() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenReturn(true);
        SeatStrategy strategy = strategy();
        OrderDO order = order();

        OrderDO result = strategy.executeCreate(booking(), () -> order);

        assertSame(order, result);
        verify(ops).confirmHold(eq(ROOM_ID), anyLong(), anyLong(), any(), eq(1001L), anyLong());
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verify(syncService, never()).addSeat(any(), anyLong(), anyLong(), any(), anyLong());
    }

    @Test
    @DisplayName("硬坑1：lua 冲突 → 40901，next 不执行、不 releaseHold、不走降级")
    void luaConflictThrows40901WithoutNext() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenReturn(false);
        SeatStrategy strategy = strategy();
        AtomicBoolean executed = new AtomicBoolean(false);

        BizException ex = assertThrows(BizException.class, () -> strategy.executeCreate(booking(), () -> {
            executed.set(true);
            return order();
        }));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        assertEquals(false, executed.get(), "冲突时不得执行 next（不能降级进 DB）");
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verify(ops, never()).confirmHold(any(), anyLong(), anyLong(), any(), any(), anyLong());
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("硬坑2：next 抛 40901（DB 或锁层冲突）→ releaseHold 后原样透出，不 confirm")
    void nextConflictReleasesHoldAndRethrows() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenReturn(true);
        SeatStrategy strategy = strategy();
        BizException conflict = new BizException(ResultCode.BOOKING_TIME_CONFLICT);

        BizException ex = assertThrows(BizException.class, () -> strategy.executeCreate(booking(), () -> {
            throw conflict;
        }));

        assertSame(conflict, ex);
        verify(ops).releaseHold(eq(ROOM_ID), anyLong(), any());
        verify(ops, never()).confirmHold(any(), anyLong(), anyLong(), any(), any(), anyLong());
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("next 抛其它 RuntimeException → releaseHold 后原样透出")
    void nextOtherExceptionReleasesHoldAndRethrows() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenReturn(true);
        SeatStrategy strategy = strategy();
        IllegalStateException boom = new IllegalStateException("db error");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> strategy.executeCreate(booking(), () -> {
                    throw boom;
                }));

        assertSame(boom, ex);
        verify(ops).releaseHold(eq(ROOM_ID), anyLong(), any());
        verify(ops, never()).confirmHold(any(), anyLong(), anyLong(), any(), any(), anyLong());
    }

    @Test
    @DisplayName("next 抛异常且 releaseHold 也失败：原始异常仍原样透出")
    void releaseFailureDoesNotMaskOriginalException() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenReturn(true);
        doThrow(new IllegalStateException("release boom"))
                .when(ops).releaseHold(any(), anyLong(), any());
        SeatStrategy strategy = strategy();
        BizException conflict = new BizException(ResultCode.BOOKING_TIME_CONFLICT);

        BizException ex = assertThrows(BizException.class, () -> strategy.executeCreate(booking(), () -> {
            throw conflict;
        }));

        assertSame(conflict, ex);
        verify(ops).releaseHold(eq(ROOM_ID), anyLong(), any());
    }

    @Test
    @DisplayName("Redis 占位异常降级：成功路径直接执行 next，不 confirm/release/addSeat")
    void redisExceptionFallbackSuccessPath() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenThrow(new IllegalStateException("redis down"));
        SeatStrategy strategy = strategy();
        OrderDO order = order();

        OrderDO result = strategy.executeCreate(booking(), () -> order);

        assertSame(order, result);
        verify(ops, never()).confirmHold(any(), anyLong(), anyLong(), any(), any(), anyLong());
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("Redis 占位异常降级：next 抛异常原样透出，同样不 confirm/release/addSeat")
    void redisExceptionFallbackFailurePath() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenThrow(new IllegalStateException("redis down"));
        SeatStrategy strategy = strategy();
        BizException conflict = new BizException(ResultCode.BOOKING_TIME_CONFLICT);

        BizException ex = assertThrows(BizException.class, () -> strategy.executeCreate(booking(), () -> {
            throw conflict;
        }));

        assertSame(conflict, ex);
        verify(ops, never()).confirmHold(any(), anyLong(), anyLong(), any(), any(), anyLong());
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("SeatOps 缺失降级：直接执行 next，不碰 syncService")
    void missingOpsFallback() {
        when(provider.getIfAvailable()).thenReturn(null);
        SeatStrategy strategy = strategy();
        OrderDO order = order();

        OrderDO result = strategy.executeCreate(booking(), () -> order);

        assertSame(order, result);
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("SeatOps 缺失且 next 抛异常：原样透出，不碰 syncService")
    void missingOpsFallbackPropagatesFailure() {
        when(provider.getIfAvailable()).thenReturn(null);
        SeatStrategy strategy = strategy();
        IllegalStateException boom = new IllegalStateException("db error");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> strategy.executeCreate(booking(), () -> {
                    throw boom;
                }));

        assertSame(boom, ex);
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("硬坑2/3：confirm 失败 → addSeat 兜底并返回 order，绝不 releaseHold")
    void confirmFailureFallsBackToAddSeatAndReturnsOrder() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenReturn(true);
        when(ops.confirmHold(eq(ROOM_ID), anyLong(), anyLong(), any(), eq(1001L), anyLong()))
                .thenThrow(new IllegalStateException("confirm boom"));
        SeatStrategy strategy = strategy();
        OrderDO order = order();

        OrderDO result = strategy.executeCreate(booking(), () -> order);

        assertSame(order, result);
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verify(syncService).addSeat(eq(ROOM_ID), anyLong(), anyLong(), eq(1001L), anyLong());
    }

    @Test
    @DisplayName("硬坑3：confirm 与 addSeat 双失败 → 仍返回 order，不 releaseHold、不抛异常")
    void confirmAndAddSeatBothFailStillReturnsOrder() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), any(), eq(30_000L)))
                .thenReturn(true);
        when(ops.confirmHold(eq(ROOM_ID), anyLong(), anyLong(), any(), eq(1001L), anyLong()))
                .thenThrow(new IllegalStateException("confirm boom"));
        doThrow(new IllegalStateException("addSeat boom"))
                .when(syncService).addSeat(any(), anyLong(), anyLong(), any(), anyLong());
        SeatStrategy strategy = strategy();
        OrderDO order = order();

        OrderDO result = strategy.executeCreate(booking(), () -> order);

        assertSame(order, result);
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verify(syncService).addSeat(eq(ROOM_ID), anyLong(), anyLong(), eq(1001L), anyLong());
    }

    @Test
    @DisplayName("取消/超时移除占位；支付成功刷新 expiresAt=0")
    void lifecycleSyncCallsSeatTable() {
        SeatStrategy strategy = strategy();

        strategy.onBookingCancelled(ROOM_ID, 1001L);
        strategy.onBookingExpired(ROOM_ID, 1002L);
        strategy.onBookingPaid(ROOM_ID, 1003L);

        verify(syncService).removeSeat(ROOM_ID, 1001L);
        verify(syncService).removeSeat(ROOM_ID, 1002L);
        verify(syncService).updateSeatExpiresAt(ROOM_ID, 1003L, 0L);
    }

    // ==================== 异步生命周期 ====================

    @Test
    @DisplayName("holdForAsync：id 为空抛 IllegalArgumentException，且不产生任何 Redis 操作")
    void holdForAsyncRequiresBookingId() {
        SeatStrategy strategy = strategy();
        BookingDO noId = booking();
        noId.setId(null);

        assertThrows(IllegalArgumentException.class, () -> strategy.holdForAsync(noId));
        assertThrows(IllegalArgumentException.class, () -> strategy.holdForAsync(null));
        verifyNoInteractions(provider, ops, syncService);
    }

    @Test
    @DisplayName("holdForAsync：lua 成功返回 bookingId 字符串，checkAndHold 收到 asyncHoldTtlMs")
    void holdForAsyncLuaSuccessUsesBookingIdAndAsyncTtl() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), eq("1001"), eq(60_000L)))
                .thenReturn(true);
        SeatStrategy strategy = strategy();

        String holdId = strategy.holdForAsync(booking());

        assertEquals("1001", holdId);
        verify(ops).checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), eq("1001"), eq(60_000L));
        verify(ops, never()).confirmHold(any(), anyLong(), anyLong(), any(), any(), anyLong());
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("holdForAsync：!held 抛 40901，不 release、不降级")
    void holdForAsyncConflictThrows40901() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), eq("1001"), eq(60_000L)))
                .thenReturn(false);
        SeatStrategy strategy = strategy();

        BizException ex = assertThrows(BizException.class, () -> strategy.holdForAsync(booking()));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verify(ops, never()).confirmHold(any(), anyLong(), anyLong(), any(), any(), anyLong());
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("holdForAsync：Redis/Lua 异常返回 null（调用方回落 sync），不外抛")
    void holdForAsyncRedisExceptionReturnsNull() {
        when(ops.checkAndHold(eq(ROOM_ID), anyLong(), anyLong(), anyLong(), eq("1001"), eq(60_000L)))
                .thenThrow(new IllegalStateException("redis down"));
        SeatStrategy strategy = strategy();

        assertNull(strategy.holdForAsync(booking()));
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("holdForAsync：SeatOps 缺失返回 null，不碰 syncService")
    void holdForAsyncMissingOpsReturnsNull() {
        when(provider.getIfAvailable()).thenReturn(null);
        SeatStrategy strategy = strategy();

        assertNull(strategy.holdForAsync(booking()));
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("confirmAfterPersist：lua 用 bookingId 字符串作 holdId 调 confirmHold，不 release")
    void confirmAfterPersistCallsConfirmHoldWithBookingId() {
        SeatStrategy strategy = strategy();

        strategy.confirmAfterPersist(booking());

        verify(ops).confirmHold(eq(ROOM_ID), anyLong(), anyLong(), eq("1001"), eq(1001L), anyLong());
        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verify(syncService, never()).addSeat(any(), anyLong(), anyLong(), any(), anyLong());
    }

    @Test
    @DisplayName("confirmAfterPersist：confirmHold 异常走 addSeat 兜底，绝不 release")
    void confirmAfterPersistFallsBackToAddSeat() {
        when(ops.confirmHold(eq(ROOM_ID), anyLong(), anyLong(), eq("1001"), eq(1001L), anyLong()))
                .thenThrow(new IllegalStateException("confirm boom"));
        SeatStrategy strategy = strategy();

        assertDoesNotThrow(() -> strategy.confirmAfterPersist(booking()));

        verify(ops, never()).releaseHold(any(), anyLong(), any());
        verify(syncService).addSeat(eq(ROOM_ID), anyLong(), anyLong(), eq(1001L), anyLong());
    }

    @Test
    @DisplayName("confirmAfterPersist：SeatOps 缺失走 addSeat 兜底")
    void confirmAfterPersistMissingOpsWritesSeat() {
        when(provider.getIfAvailable()).thenReturn(null);
        SeatStrategy strategy = strategy();

        strategy.confirmAfterPersist(booking());

        verify(syncService).addSeat(eq(ROOM_ID), anyLong(), anyLong(), eq(1001L), anyLong());
    }

    @Test
    @DisplayName("confirmAfterPersist：id 为空直接返回，不碰任何组件")
    void confirmAfterPersistNullIdDoesNothing() {
        SeatStrategy strategy = strategy();
        BookingDO noId = booking();
        noId.setId(null);

        strategy.confirmAfterPersist(noId);
        strategy.confirmAfterPersist(null);

        verifyNoInteractions(provider, ops, syncService);
    }

    @Test
    @DisplayName("releaseAfterFailure：lua 用 bookingId 字符串作 holdId 调 releaseHold，不碰正式占位")
    void releaseAfterFailureCallsReleaseHoldWithBookingId() {
        SeatStrategy strategy = strategy();

        strategy.releaseAfterFailure(booking());

        verify(ops).releaseHold(eq(ROOM_ID), anyLong(), eq("1001"));
        verify(ops, never()).confirmHold(any(), anyLong(), anyLong(), any(), any(), anyLong());
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("releaseAfterFailure：releaseHold 异常只 WARN 不抛")
    void releaseAfterFailureSwallowsException() {
        doThrow(new IllegalStateException("release boom"))
                .when(ops).releaseHold(eq(ROOM_ID), anyLong(), eq("1001"));
        SeatStrategy strategy = strategy();

        assertDoesNotThrow(() -> strategy.releaseAfterFailure(booking()));

        verify(ops).releaseHold(eq(ROOM_ID), anyLong(), eq("1001"));
        verifyNoInteractions(syncService);
    }

    @Test
    @DisplayName("releaseAfterFailure：SeatOps 缺失/id 为空均空操作")
    void releaseAfterFailureNoOpCases() {
        when(provider.getIfAvailable()).thenReturn(null);
        strategy().releaseAfterFailure(booking());
        verifyNoInteractions(syncService);

        when(provider.getIfAvailable()).thenReturn(ops);
        SeatStrategy strategy = strategy();
        BookingDO noId = booking();
        noId.setId(null);
        strategy.releaseAfterFailure(noId);
        strategy.releaseAfterFailure(null);
        verify(ops, never()).releaseHold(any(), anyLong(), any());
    }
}
