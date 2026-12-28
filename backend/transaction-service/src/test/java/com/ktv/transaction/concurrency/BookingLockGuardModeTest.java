package com.ktv.transaction.concurrency;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.lock.GuardLockStrategy;
import com.ktv.transaction.booking.lock.LockMode;
import com.ktv.transaction.booking.lock.LockStrategy;
import com.ktv.transaction.booking.lock.RedissonLockStrategy;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V2 开关回滚：booking.lock.mode=guard（默认值）。
 *
 * <p>验证 guard 模式不创建 Redisson 客户端、不连 Redis，下单行为与老版本完全一致；
 * 这就是验收不通过时把开关改回 guard 的回滚路径。
 */
@SpringBootTest(properties = "booking.lock.mode=guard")
@DisplayName("V2 开关回滚 guard")
class BookingLockGuardModeTest extends AbstractTransactionDbTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private LockMode lockMode;

    @Autowired
    private LockStrategy lockStrategy;

    @Test
    @DisplayName("guard 模式：不创建 Redisson 客户端，预约照常走 Guard")
    void guardModeSkipsRedissonAndStillWorks() {
        assertEquals(LockMode.GUARD, lockMode);
        assertEquals("guard", lockMode.logValue());
        assertTrue(lockStrategy instanceof GuardLockStrategy, "guard 模式应注入 GuardLockStrategy");
        assertEquals(0, applicationContext.getBeanNamesForType(RedissonLockStrategy.class).length,
                "guard 模式不应注册 RedissonLockStrategy");
        assertEquals(0, applicationContext.getBeanNamesForType(RedissonClient.class).length,
                "guard 模式不应创建 Redisson 客户端");

        LocalDateTime start = tomorrowAt(20);
        BookingCreatedVO created = bookingService.createBooking(CUSTOMER_A, bookingDto(start)).booking();

        assertNotNull(created.getBookingId());
        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID));

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.createBooking(CUSTOMER_B, bookingDto(start)));
        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
    }

    private static BookingCreateDTO bookingDto(LocalDateTime start) {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(TEST_ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(start);
        return dto;
    }
}
