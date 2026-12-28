package com.ktv.transaction.integration.support;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.jayway.jsonpath.JsonPath;
import com.ktv.common.auth.AuthHeaders;
import com.ktv.transaction.booking.scheduler.BookingScheduler;
import com.ktv.transaction.client.RoomReadClient;
import com.ktv.transaction.client.RoomTypeReadClient;
import com.ktv.transaction.client.SetMealReadClient;
import com.ktv.transaction.client.StoreReadClient;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.RoomTypeReadDTO;
import com.ktv.transaction.client.dto.SetMealReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 测试基类：真实 MySQL（ktv_transaction_db），跨服务 Feign 用替身。
 *
 * <p>约定：
 * <ul>
 *   <li>身份通过 X-Account-* 头模拟网关注入，不解析 Bearer；</li>
 *   <li>所有测试数据使用固定的 M5TEST 客户/门店/包厢 ID，前后各清理一次；</li>
 *   <li>不包测试级事务：并发用例需要每个线程自己的事务。</li>
 * </ul>
 */
@SpringBootTest(properties = {
        "spring.datasource.hikari.maximum-pool-size=30",
        "spring.datasource.hikari.minimum-idle=5",
        "spring.datasource.hikari.connection-timeout=10000"
})
public abstract class AbstractTransactionDbTest {

    protected static final long CUSTOMER_A = 9_100_001L;
    protected static final long CUSTOMER_B = 9_100_002L;

    protected static final long TEST_STORE_ID = 9_200_001L;
    protected static final long OTHER_STORE_ID = 9_200_002L;

    protected static final long TEST_ROOM_ID = 9_300_001L;
    protected static final long OTHER_ROOM_ID = 9_300_002L;

    protected static final long ROOM_TYPE_ID = 9_400_001L;
    protected static final long SET_MEAL_ID = 9_500_001L;

    protected static final long PACKAGE_PRICE = 12_800L;
    protected static final int DURATION_MINUTES = 120;

    private static final DateTimeFormatter REQUEST_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'+08:00'");

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected WebApplicationContext webApplicationContext;

    @MockitoBean
    protected SetMealReadClient setMealReadClient;
    @MockitoBean
    protected RoomReadClient roomReadClient;
    @MockitoBean
    protected RoomTypeReadClient roomTypeReadClient;
    @MockitoBean
    protected StoreReadClient storeReadClient;
    /** 测试中不跑真实定时扫描，避免每次启动都扫到演示数据。 */
    @MockitoBean
    protected BookingScheduler bookingScheduler;

    protected MockMvc mockMvc;

    @BeforeEach
    void setUpBase() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        cleanTestData();
        jdbc.update("INSERT INTO room_booking_guard (room_id) VALUES (?)", TEST_ROOM_ID);
        jdbc.update("INSERT INTO room_booking_guard (room_id) VALUES (?)", OTHER_ROOM_ID);
        stubRemoteData();
    }

    @AfterEach
    void tearDownBase() {
        cleanTestData();
    }

    private void stubRemoteData() {
        when(setMealReadClient.requireById(SET_MEAL_ID)).thenReturn(new SetMealReadDTO(
                SET_MEAL_ID, "M5TEST 2小时套餐", PACKAGE_PRICE, DURATION_MINUTES,
                "ON_SALE", List.of(ROOM_TYPE_ID)));
        when(storeReadClient.requireById(TEST_STORE_ID)).thenReturn(new StoreReadDTO(
                TEST_STORE_ID, "M5TEST 一号店", "杭州市", "西湖区", "测试路1号", "0571-00000000",
                "OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(storeReadClient.requireById(OTHER_STORE_ID)).thenReturn(new StoreReadDTO(
                OTHER_STORE_ID, "M5TEST 二号店", "杭州市", "拱墅区", "测试路2号", "0571-00000001",
                "OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenReturn(
                new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
        when(roomReadClient.requireById(TEST_ROOM_ID)).thenReturn(new RoomReadDTO(
                TEST_ROOM_ID, TEST_STORE_ID, ROOM_TYPE_ID, "M5TEST-V01", "ENABLED", "小包", 6, 2, 8));
        when(roomReadClient.requireById(OTHER_ROOM_ID)).thenReturn(new RoomReadDTO(
                OTHER_ROOM_ID, OTHER_STORE_ID, ROOM_TYPE_ID, "M5TEST-V02", "ENABLED", "小包", 6, 2, 8));
    }

    /** 只清 M5TEST 固定 ID 的数据，不碰演示库里的 BK2026 数据。 */
    private void cleanTestData() {
        String eventSql = "DELETE e FROM device_event e JOIN booking b ON b.id = e.booking_id"
                + " WHERE b.store_id IN (?, ?) OR b.customer_id IN (?, ?)";
        jdbc.update(eventSql, TEST_STORE_ID, OTHER_STORE_ID, CUSTOMER_A, CUSTOMER_B);

        String orderSql = "DELETE o FROM orders o JOIN booking b ON b.id = o.booking_id"
                + " WHERE b.store_id IN (?, ?) OR b.customer_id IN (?, ?)";
        jdbc.update(orderSql, TEST_STORE_ID, OTHER_STORE_ID, CUSTOMER_A, CUSTOMER_B);
        // 兜底：booking 已被清掉的孤儿订单（避免上次异常中断残留）
        jdbc.update("DELETE FROM orders WHERE customer_id IN (?, ?)", CUSTOMER_A, CUSTOMER_B);

        jdbc.update("DELETE FROM booking WHERE store_id IN (?, ?) OR customer_id IN (?, ?)",
                TEST_STORE_ID, OTHER_STORE_ID, CUSTOMER_A, CUSTOMER_B);
        jdbc.update("DELETE FROM room_booking_guard WHERE room_id IN (?, ?)",
                TEST_ROOM_ID, OTHER_ROOM_ID);
    }

    // ------------------------------------------------------------------ 请求构造

    protected HttpHeaders asCustomer(long customerId) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(AuthHeaders.ACCOUNT_ID, String.valueOf(customerId));
        headers.set(AuthHeaders.ACCOUNT_TYPE, "CUSTOMER");
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    protected HttpHeaders asStoreStaff(long storeId) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(AuthHeaders.ACCOUNT_ID, "9200001");
        headers.set(AuthHeaders.ACCOUNT_TYPE, "STAFF");
        headers.set(AuthHeaders.ROLE, "2");
        headers.set(AuthHeaders.STORE_ID, String.valueOf(storeId));
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    protected HttpHeaders asHeadquarter() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(AuthHeaders.ACCOUNT_ID, "9200000");
        headers.set(AuthHeaders.ACCOUNT_TYPE, "STAFF");
        headers.set(AuthHeaders.ROLE, "1");
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    protected MockHttpServletRequestBuilder withHeaders(MockHttpServletRequestBuilder builder, HttpHeaders headers) {
        builder.headers(headers);
        return builder;
    }

    protected String isoTime(LocalDateTime time) {
        return time.format(REQUEST_TIME);
    }

    /** 明天某整点（营业时段内、且一定晚于当前时间）。 */
    protected LocalDateTime tomorrowAt(int hour) {
        return LocalDate.now().plusDays(1).atTime(hour, 0);
    }

    protected MvcResult createBookingViaApi(long customerId, LocalDateTime start) throws Exception {
        String body = "{\"roomId\":\"" + TEST_ROOM_ID + "\",\"setMealId\":\"" + SET_MEAL_ID
                + "\",\"startTime\":\"" + isoTime(start) + "\"}";
        return mockMvc.perform(post("/api/bookings")
                        .headers(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
    }

    protected static long bookingIdOf(MvcResult result) throws Exception {
        return Long.parseLong(JsonPath.read(responseBody(result), "$.data.bookingId").toString());
    }

    protected static long orderIdOf(MvcResult result) throws Exception {
        return Long.parseLong(JsonPath.read(responseBody(result), "$.data.orderId").toString());
    }

    protected static String responseBody(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ 数据库夹具

    protected long insertBooking(long customerId, long storeId, long roomId, String status,
                                 LocalDateTime start, LocalDateTime end, LocalDateTime expiresAt) {
        long id = IdWorker.getId();
        jdbc.update("INSERT INTO booking (id, booking_no, customer_id, store_id, store_name, room_id,"
                        + " room_name, room_type_id, room_type_name, set_meal_id, set_meal_name,"
                        + " package_price, duration_minutes, start_time, end_time, booking_status,"
                        + " expires_at, deleted) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0)",
                id, "T" + id, customerId, storeId, "M5TEST 门店", roomId, "M5TEST-V01",
                ROOM_TYPE_ID, "小包", SET_MEAL_ID, "M5TEST 2小时套餐", PACKAGE_PRICE,
                DURATION_MINUTES, start, end, status, expiresAt);
        return id;
    }

    protected long insertOrder(long bookingId, long customerId, String paymentStatus) {
        long id = IdWorker.getId();
        jdbc.update("INSERT INTO orders (id, order_no, booking_id, customer_id, total_amount,"
                        + " payable_amount, paid_amount, payment_status, payment_channel, expires_at,"
                        + " paid_at, deleted) VALUES (?,?,?,?,?,?,?,?,?,?,NULL,0)",
                id, "T" + id, bookingId, customerId, PACKAGE_PRICE, PACKAGE_PRICE, 0L,
                paymentStatus, "PLATFORM_MOCK", LocalDateTime.now().plusMinutes(15));
        return id;
    }

    protected long insertOpenDoorEvent(long bookingId, long roomId) {
        long id = IdWorker.getId();
        jdbc.update("INSERT INTO device_event (id, booking_id, room_id, event_type, event_status,"
                        + " idempotency_key, occurred_at, deleted) VALUES (?,?,?,'OPEN_DOOR','SUCCESS',?,NOW(),0)",
                id, bookingId, roomId, "M5TEST-OPEN_DOOR:" + bookingId);
        return id;
    }

    protected String bookingStatus(long bookingId) {
        return jdbc.queryForObject("SELECT booking_status FROM booking WHERE id = ?", String.class, bookingId);
    }

    protected String paymentStatus(long orderId) {
        return jdbc.queryForObject("SELECT payment_status FROM orders WHERE id = ?", String.class, orderId);
    }

    protected long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }
}
