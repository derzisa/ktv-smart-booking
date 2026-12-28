package com.ktv.transaction.booking.seat;

import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.order.entity.OrderDO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * DbSeatStrategy 单元测试：默认档完全不碰 Redis/SeatOps，直通 next，生命周期空操作。
 */
@DisplayName("DbSeatStrategy 默认空操作")
class DbSeatStrategyTest {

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

    @Test
    @DisplayName("db 直通：不碰 SeatOps/syncService，直接执行 next；生命周期方法仍空操作")
    void dbModeRunsNextDirectly() {
        SeatStrategy strategy = new DbSeatStrategy();
        OrderDO order = new OrderDO();
        order.setId(88L);

        OrderDO result = strategy.executeCreate(booking(), () -> order);

        assertSame(order, result);
        assertEquals(SeatJudgeMode.DB, strategy.getMode());
        strategy.onBookingCancelled(ROOM_ID, 1001L);
        strategy.onBookingExpired(ROOM_ID, 1001L);
        strategy.onBookingPaid(ROOM_ID, 1001L);
        verifyNoInteractions(provider, ops, syncService);
    }

    @Test
    @DisplayName("已删除的 lua_shadow 配置回落 db：直通 next，不碰 Redis")
    void removedShadowModeFallsBackToDb() {
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse("lua_shadow"));
        SeatStrategy strategy = new DbSeatStrategy();
        OrderDO order = new OrderDO();
        order.setId(88L);

        OrderDO result = strategy.executeCreate(booking(), () -> order);

        assertSame(order, result);
        assertEquals(SeatJudgeMode.DB, strategy.getMode());
        verifyNoInteractions(provider, ops, syncService);
    }

    @Test
    @DisplayName("holdForAsync：db 模式返回 null，不碰 SeatOps/Redis")
    void holdForAsyncDbModeReturnsNull() {
        SeatStrategy strategy = new DbSeatStrategy();

        assertNull(strategy.holdForAsync(booking()));
        verifyNoInteractions(provider, ops, syncService);
    }

    @Test
    @DisplayName("confirmAfterPersist：db 模式直接返回，不碰 SeatOps/syncService")
    void confirmAfterPersistDbModeDoesNothing() {
        SeatStrategy strategy = new DbSeatStrategy();

        strategy.confirmAfterPersist(booking());

        verifyNoInteractions(provider, ops, syncService);
    }
}
