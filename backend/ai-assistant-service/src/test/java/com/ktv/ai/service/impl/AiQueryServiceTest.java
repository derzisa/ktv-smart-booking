package com.ktv.ai.service.impl;

import com.ktv.ai.client.BookingClient;
import com.ktv.ai.client.RoomReadClient;
import com.ktv.ai.client.SetMealReadClient;
import com.ktv.ai.client.StoreReadClient;
import com.ktv.ai.model.dto.client.InternalAiBookingCreateRequest;
import com.ktv.ai.model.dto.client.RoomReadDTO;
import com.ktv.ai.model.dto.client.SetMealReadDTO;
import com.ktv.ai.model.dto.client.StoreReadDTO;
import com.ktv.ai.model.record.tool.AvailableRoomItem;
import com.ktv.ai.model.record.tool.AvailableRoomsResult;
import com.ktv.ai.model.record.tool.BookingDetailResult;
import com.ktv.ai.model.record.tool.BookingItem;
import com.ktv.ai.model.record.tool.PackageItem;
import com.ktv.ai.model.record.tool.PackageListResult;
import com.ktv.ai.model.record.tool.StoreRoomsResult;
import com.ktv.ai.model.record.tool.StoreSearchItem;
import com.ktv.ai.model.record.tool.StoreSearchResult;
import com.ktv.ai.model.vo.client.BlockedIntervalVO;
import com.ktv.ai.model.vo.client.BookingPrecheckVO;
import com.ktv.ai.model.vo.client.BookingVO;
import com.ktv.ai.model.vo.client.RoomRealtimeVO;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import feign.FeignException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AiQueryService 只读聚合单测：searchStores（50 全量/附件 hint null）、listStoreRooms、
 * queryAvailableRooms（批量房态/3 分钟缓冲/跨夜/容量/上限）、queryPackages（合并门店/房型过滤+时长升序）、
 * precheckBooking、getBookingDetail。
 */
@DisplayName("AiQueryService 只读聚合")
class AiQueryServiceTest {

    private static final long STORE_ID = 1001L;
    private static final long ROOM_TYPE_ID = 3001L;
    private static final long SET_MEAL_ID = 4001L;
    private static final long CUSTOMER_ID = 7001L;

    private StoreReadClient storeReadClient;
    private RoomReadClient roomReadClient;
    private SetMealReadClient setMealReadClient;
    private BookingClient bookingClient;
    private AiQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        storeReadClient = mock(StoreReadClient.class);
        roomReadClient = mock(RoomReadClient.class);
        setMealReadClient = mock(SetMealReadClient.class);
        bookingClient = mock(BookingClient.class);
        service = new AiQueryServiceImpl(storeReadClient, roomReadClient, setMealReadClient, bookingClient);
    }

    // ==================== searchStores ====================

    @Test
    @DisplayName("searchStores：内部按 50 拉取、全部返回（不截断为 20）；total/truncated/hint 仅给模型，附件 hint 恒 null")
    void searchStoresReturnsAllUpToFifty() {
        List<StoreReadDTO> records = new ArrayList<>();
        for (long i = 1; i <= 23; i++) {
            records.add(new StoreReadDTO(1000L + i, "门店" + i, "杭州市", "西湖区", "路" + i,
                    "0571-0000" + i, "OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        }
        records.add(new StoreReadDTO(9999L, "关闭店", "杭州市", "拱墅区", "莫干山路", "0571-9999",
                "CLOSED", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(storeReadClient.requirePage(1, 50, "杭州", "OPEN", "西湖"))
                .thenReturn(new PageResult<>(records, 23, 1, 50));

        StoreSearchResult result = service.searchStores(" 杭州 ", " 西湖 ");

        assertNull(result.error());
        assertEquals(23, result.stores().size(), "23 家全部返回");
        assertEquals(23, result.total());
        assertFalse(result.truncated());
        assertNull(result.hint());
        StoreSearchItem item = result.stores().get(0);
        assertEquals(1001L, item.id());
        assertEquals("OPEN", item.status());
        assertEquals(LocalTime.of(10, 0), item.openTime());
        // 附件 hint 恒 null（即使模型结果 hint 非空）
        StoreSearchResult withHint = new StoreSearchResult(result.stores(), 23, false, "模型可见 hint", null);
        assertNull(withHint.toAttachment().getHint());
        assertEquals(23, withHint.toAttachment().getStores().size());
        verify(storeReadClient).requirePage(1, 50, "杭州", "OPEN", "西湖");
    }

    @Test
    @DisplayName("searchStores：超过 50 家时 truncated=true + 模型 hint；空结果空数组 + 重查 hint；空白参数传 null")
    void searchStoresTruncatedEmptyAndBlankParams() {
        List<StoreReadDTO> records = new ArrayList<>();
        for (long i = 1; i <= 50; i++) {
            records.add(new StoreReadDTO(1000L + i, "门店" + i, "杭州市", "西湖区", "路" + i,
                    "0571-0000" + i, "OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        }
        when(storeReadClient.requirePage(1, 50, null, "OPEN", null))
                .thenReturn(new PageResult<>(records, 60, 1, 50));
        StoreSearchResult truncated = service.searchStores("  ", null);
        assertEquals(50, truncated.stores().size());
        assertEquals(60, truncated.total());
        assertTrue(truncated.truncated());
        assertNotNull(truncated.hint());
        assertTrue(truncated.hint().contains("searchStores"));
        assertNull(truncated.toAttachment().getHint());

        when(storeReadClient.requirePage(1, 50, null, "OPEN", null))
                .thenReturn(new PageResult<>(null, 0, 1, 50));
        StoreSearchResult empty = service.searchStores("  ", null);
        assertTrue(empty.stores().isEmpty());
        assertEquals(0, empty.total());
        assertFalse(empty.truncated());
        assertNotNull(empty.hint());
        // 空结果 hint 不诱导兜底列全部门店
        assertTrue(empty.hint().contains("未查到匹配门店"));
        assertTrue(empty.hint().contains("请如实告知用户并请其核对门店名或提供城市/关键字"));
        assertTrue(empty.hint().contains("不要改用无筛选条件查询列出全部门店"));
        assertTrue(empty.hint().contains("不要断定门店不存在或未营业"));
        assertNull(empty.toAttachment().getHint(), "附件 hint 恒 null（空结果 hint 仅模型可见）");
    }

    // ==================== searchStores 模糊兜底 ====================

    private static StoreReadDTO namedStore(long id, String name, String city) {
        return new StoreReadDTO(id, name, city, "区", "地址", "0571-0000", "OPEN",
                LocalTime.of(10, 0), LocalTime.of(2, 0));
    }

    @Test
    @DisplayName("模糊兜底：112星洲-星河广场店 / 星洲-星河广场1店 / 星河广场 均命中 星洲-星河广场店（附件 hint 仍 null）")
    void searchStoresFuzzyFallbackHitsTypoVariants() {
        List<StoreReadDTO> all = List.of(
                namedStore(2001L, "星洲-星河广场店", "南昌市"),
                namedStore(2002L, "云溪文化广场店", "杭州市"));
        for (String keyword : List.of("112星洲-星河广场店", "星洲-星河广场1店", "星河广场")) {
            when(storeReadClient.requirePage(1, 50, null, "OPEN", keyword))
                    .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
            when(storeReadClient.requirePage(1, 50, null, "OPEN", null))
                    .thenReturn(new PageResult<>(all, 2, 1, 50));

            StoreSearchResult result = service.searchStores(null, keyword);

            assertNull(result.error());
            assertEquals(1, result.stores().size(), keyword + " 应命中 1 家候选");
            assertEquals("星洲-星河广场店", result.stores().get(0).name());
            assertEquals(1, result.total());
            assertFalse(result.truncated());
            assertEquals(AiQueryServiceImpl.CANDIDATE_HINT, result.hint());
            assertNull(result.toAttachment().getHint(), "附件 hint 仍恒 null");
            assertEquals(1, result.toAttachment().getStores().size());
        }
    }

    @Test
    @DisplayName("模糊兜底：星悦KTV / 星悦广场二店 无候选 → 沿用空结果 hint；city 过滤优先不跨城误匹配")
    void searchStoresFuzzyNoCandidateAndCityFilter() {
        List<StoreReadDTO> all = List.of(
                namedStore(2001L, "星洲-星河广场店", "南昌市"),
                namedStore(2002L, "云溪文化广场店", "杭州市"));
        for (String keyword : List.of("星悦KTV", "星悦广场二店")) {
            when(storeReadClient.requirePage(1, 50, null, "OPEN", keyword))
                    .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
            when(storeReadClient.requirePage(1, 50, null, "OPEN", null))
                    .thenReturn(new PageResult<>(all, 2, 1, 50));
            StoreSearchResult result = service.searchStores(null, keyword);
            assertTrue(result.stores().isEmpty(), keyword + " 不应有候选");
            assertNotNull(result.hint());
            assertTrue(result.hint().contains("未查到匹配门店"));
            assertTrue(result.hint().contains("不要改用无筛选条件查询列出全部门店"));
        }

        // city=杭州 + keyword 星洲星河广场：第二次仍带 city=杭州，只拿到杭州门店 → 0 候选（不跨城）
        org.mockito.Mockito.clearInvocations(storeReadClient);
        when(storeReadClient.requirePage(1, 50, "杭州", "OPEN", "星洲星河广场"))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
        when(storeReadClient.requirePage(1, 50, "杭州", "OPEN", null))
                .thenReturn(new PageResult<>(List.of(namedStore(2002L, "云溪文化广场店", "杭州市")), 1, 1, 50));
        StoreSearchResult cityFiltered = service.searchStores("杭州", "星洲星河广场");
        assertTrue(cityFiltered.stores().isEmpty());
        assertNotNull(cityFiltered.hint());
        verify(storeReadClient).requirePage(1, 50, "杭州", "OPEN", null);
        // city 有效（杭州下存在营业门店）→ 严格不跨城、不忽略 city 重试
        verify(storeReadClient, never()).requirePage(1, 50, null, "OPEN", null);
    }

    @Test
    @DisplayName("模糊兜底 city 无效放行：city=星洲（该 city 无营业门店）→ 忽略 city 命中 星洲-星河广场店；星悦KTV 仍 0 候选")
    void searchStoresFuzzyInvalidCityFallsBackToAllCities() {
        List<StoreReadDTO> all = List.of(
                namedStore(2001L, "星洲-星河广场店", "南昌市"),
                namedStore(2002L, "云溪文化广场店", "杭州市"));
        // city=星洲 + keyword=112星洲-星河广场店：首次 LIKE 0 → 带 city 兜底 fetch 总数 0（星洲不是城市）→ 忽略 city 再兜底命中
        when(storeReadClient.requirePage(1, 50, "星洲", "OPEN", "112星洲-星河广场店"))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
        when(storeReadClient.requirePage(1, 50, "星洲", "OPEN", null))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
        when(storeReadClient.requirePage(1, 50, null, "OPEN", null))
                .thenReturn(new PageResult<>(all, 2, 1, 50));

        StoreSearchResult hit = service.searchStores("星洲", "112星洲-星河广场店");

        assertNull(hit.error());
        assertEquals(1, hit.stores().size());
        assertEquals("星洲-星河广场店", hit.stores().get(0).name());
        assertEquals(1, hit.total());
        assertFalse(hit.truncated());
        assertEquals(AiQueryServiceImpl.CANDIDATE_HINT, hit.hint());
        assertNull(hit.toAttachment().getHint(), "附件 hint 仍恒 null");
        verify(storeReadClient).requirePage(1, 50, "星洲", "OPEN", null);
        verify(storeReadClient).requirePage(1, 50, null, "OPEN", null);

        // city=星洲 + keyword=星悦KTV → 忽略 city 后仍 0 候选（不返回无关门店）
        when(storeReadClient.requirePage(1, 50, "星洲", "OPEN", "星悦KTV"))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
        StoreSearchResult miss = service.searchStores("星洲", "星悦KTV");
        assertTrue(miss.stores().isEmpty());
        assertNotNull(miss.hint());
        assertTrue(miss.hint().contains("未查到匹配门店"));
        assertTrue(miss.hint().contains("不要改用无筛选条件查询列出全部门店"));
    }

    @Test
    @DisplayName("模糊兜底：多候选按分数降序+storeId升序且最多 3 家；首次 LIKE 有结果不触发兜底（不二次查询）")
    void searchStoresFuzzyMultipleCandidatesSortedAndLimited() {
        List<StoreReadDTO> all = List.of(
                namedStore(2004L, "星洲-星河广场店", "南昌市"),
                namedStore(2003L, "星洲-星河广场分店", "南昌市"),
                namedStore(2002L, "星洲-星河广场2店", "南昌市"),
                namedStore(2001L, "星河广场", "南昌市"));
        when(storeReadClient.requirePage(1, 50, null, "OPEN", "星河广场"))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
        when(storeReadClient.requirePage(1, 50, null, "OPEN", null))
                .thenReturn(new PageResult<>(all, 4, 1, 50));

        StoreSearchResult result = service.searchStores(null, "星河广场");

        assertEquals(3, result.stores().size(), "最多 3 家候选");
        assertEquals(3, result.total());
        assertFalse(result.truncated());
        // 100（完全相等：星河广场）→ 90 同分按 storeId 升序（2002, 2004）→ 89（2003）被上限截掉
        assertEquals(2001L, result.stores().get(0).id());
        assertEquals(2002L, result.stores().get(1).id());
        assertEquals(2004L, result.stores().get(2).id());

        // 首次 LIKE 有结果：不触发兜底（不二次查询）
        org.mockito.Mockito.clearInvocations(storeReadClient);
        when(storeReadClient.requirePage(1, 50, null, "OPEN", "星洲-星河广场店"))
                .thenReturn(new PageResult<>(List.of(namedStore(2004L, "星洲-星河广场店", "南昌市")), 1, 1, 50));
        StoreSearchResult direct = service.searchStores(null, "星洲-星河广场店");
        assertEquals(1, direct.stores().size());
        assertNull(direct.hint());
        verify(storeReadClient, never()).requirePage(1, 50, null, "OPEN", null);
    }

    @Test
    @DisplayName("店名编号保护：2店命中；不带编号返回 2 家候选；3店/单店错编号均 0 候选（不拿 1/2 店顶替）")
    void searchStoresFuzzyNumberProtection() {
        List<StoreReadDTO> twoBranches = List.of(
                namedStore(3001L, "XX-星河广场1店", "南昌市"),
                namedStore(3002L, "XX-星河广场2店", "南昌市"));

        // keyword XX-星河广场2店：LIKE 直接命中 2 店（不进兜底）
        when(storeReadClient.requirePage(1, 50, null, "OPEN", "XX-星河广场2店"))
                .thenReturn(new PageResult<>(List.of(twoBranches.get(1)), 1, 1, 50));
        StoreSearchResult direct = service.searchStores(null, "XX-星河广场2店");
        assertEquals(1, direct.stores().size());
        assertEquals(3002L, direct.stores().get(0).id());
        assertNull(direct.hint());

        // keyword XX-星河广场店（不带编号）：兜底返回 2 家候选（id 升序）
        when(storeReadClient.requirePage(1, 50, null, "OPEN", "XX-星河广场店"))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
        when(storeReadClient.requirePage(1, 50, null, "OPEN", null))
                .thenReturn(new PageResult<>(twoBranches, 2, 1, 50));
        StoreSearchResult noDigit = service.searchStores(null, "XX-星河广场店");
        assertEquals(2, noDigit.stores().size());
        assertEquals(3001L, noDigit.stores().get(0).id());
        assertEquals(3002L, noDigit.stores().get(1).id());
        assertEquals(AiQueryServiceImpl.CANDIDATE_HINT, noDigit.hint());

        // keyword XX-星河广场3店：编号 3 与 1/2 都不等 → 0 候选
        when(storeReadClient.requirePage(1, 50, null, "OPEN", "XX-星河广场3店"))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
        StoreSearchResult wrongBranch = service.searchStores(null, "XX-星河广场3店");
        assertTrue(wrongBranch.stores().isEmpty(), "编号不同不得串店");
        assertNotNull(wrongBranch.hint());
        assertTrue(wrongBranch.hint().contains("未查到匹配门店"));

        // 单店 XX-星河广场1店 + keyword XX-星河广场2店 → 0 候选
        when(storeReadClient.requirePage(1, 50, null, "OPEN", "XX-星河广场2店"))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 50));
        when(storeReadClient.requirePage(1, 50, null, "OPEN", null))
                .thenReturn(new PageResult<>(List.of(twoBranches.get(0)), 1, 1, 50));
        StoreSearchResult single = service.searchStores(null, "XX-星河广场2店");
        assertTrue(single.stores().isEmpty());
        assertNotNull(single.hint());
    }

    // ==================== listStoreRooms ====================

    @Test
    @DisplayName("listStoreRooms：不需要时间，按房型可选过滤、最多 20 间；门店未营业 40905 / 不存在 40401 / 参数 40001")
    void listStoreRoomsFiltersAndValidatesStore() {
        stubOpenStore();
        List<RoomReadDTO> rooms = new ArrayList<>();
        for (long i = 1; i <= 22; i++) {
            rooms.add(new RoomReadDTO(2000L + i, STORE_ID, i <= 21 ? ROOM_TYPE_ID : 3002L, "V" + i,
                    "ENABLED", i <= 21 ? "小包" : "中包", 4, 2, 4));
        }
        rooms.add(new RoomReadDTO(2099L, STORE_ID, ROOM_TYPE_ID, "V99", "DISABLED", "小包", 4, 2, 4));
        when(roomReadClient.requirePage(STORE_ID, 1, 50, null, "ENABLED", null))
                .thenReturn(new PageResult<>(rooms, rooms.size(), 1, 50));

        StoreRoomsResult all = service.listStoreRooms(STORE_ID, null);
        assertNull(all.error());
        assertEquals("测试门店", all.storeName());
        assertEquals(20, all.rooms().size(), "最多 20 间");
        assertEquals(2001L, all.rooms().get(0).roomId());
        assertNull(all.toAttachment().getRooms().get(0).getAvailable());

        StoreRoomsResult filtered = service.listStoreRooms(STORE_ID, 3002L);
        assertEquals(1, filtered.rooms().size());
        assertEquals(2022L, filtered.rooms().get(0).roomId());

        assertParamError(() -> service.listStoreRooms(null, null), "门店ID必须为正整数");
        assertParamError(() -> service.listStoreRooms(STORE_ID, 0L), "房型ID必须为正整数");

        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("CLOSED"));
        assertEquals(ResultCode.STORE_NOT_OPEN, assertThrows(BizException.class,
                () -> service.listStoreRooms(STORE_ID, null)).getResultCode());

        when(storeReadClient.requireById(9999L)).thenThrow(mock(FeignException.NotFound.class));
        assertEquals(ResultCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.listStoreRooms(9999L, null)).getResultCode());
    }

    // ==================== queryAvailableRooms ====================

    @Test
    @DisplayName("queryAvailableRooms：批量房态判断可约（可约优先），容量参数透传，不逐房查详情")
    void queryAvailableRoomsUsesBatchRealtimeAndSortsAvailableFirst() {
        LocalDate date = LocalDate.now().plusDays(1);
        LocalDateTime start = date.atTime(20, 0);
        stubOpenStore();
        when(roomReadClient.requirePage(STORE_ID, 1, 50, null, "ENABLED", 4)).thenReturn(new PageResult<>(
                List.of(room(2001L, 2, 6), room(2002L, 2, 8), room(2003L, 2, 4)), 3, 1, 50));
        when(bookingClient.requireListRoomRealtime(STORE_ID, date)).thenReturn(List.of(
                realtime(2001L, List.of(blocked(start, start.plusMinutes(63), "OCCUPIED"))),
                realtime(2002L, List.of()),
                realtime(2003L, List.of(blocked(start.minusMinutes(30), start.plusMinutes(30), "CLOSED")))));

        AvailableRoomsResult result = service.queryAvailableRooms(STORE_ID, start, 120, 4);

        assertNull(result.error());
        assertEquals("测试门店", result.storeName());
        assertEquals(start, result.startTime());
        assertEquals(start.plusMinutes(120), result.endTime());
        assertEquals(120, result.durationMinutes());
        assertEquals(3, result.totalRooms());
        assertEquals(1, result.availableCount());
        assertEquals(3, result.rooms().size());
        assertEquals(2002L, result.rooms().get(0).roomId());
        assertTrue(result.rooms().get(0).available());
        assertNull(result.rooms().get(0).reason());
        assertEquals(2001L, result.rooms().get(1).roomId());
        assertFalse(result.rooms().get(1).available());
        assertEquals("OCCUPIED", result.rooms().get(1).reason());
        assertEquals(2003L, result.rooms().get(2).roomId());
        assertEquals("CLOSED", result.rooms().get(2).reason());
        assertEquals("小包", result.rooms().get(0).roomTypeName());
        assertEquals("AVAILABILITY", result.toAttachment().getMode());

        verify(roomReadClient).requirePage(STORE_ID, 1, 50, null, "ENABLED", 4);
        verify(bookingClient).requireListRoomRealtime(STORE_ID, date);
    }

    @Test
    @DisplayName("queryAvailableRooms：3 分钟缓冲边界与冲突 SQL 等价（尾部 22:02 冲突 / 22:03 可约，头部 20:01 冲突）")
    void queryAvailableRoomsBufferBoundaries() {
        LocalDate date = LocalDate.now().plusDays(1);
        LocalDateTime start = date.atTime(20, 0);
        LocalDateTime end = start.plusMinutes(120);
        stubOpenStore();
        when(roomReadClient.requirePage(STORE_ID, 1, 50, null, "ENABLED", null)).thenReturn(new PageResult<>(
                List.of(room(2001L, 2, 6), room(2002L, 2, 6), room(2003L, 2, 6)), 3, 1, 50));
        when(bookingClient.requireListRoomRealtime(STORE_ID, date)).thenReturn(List.of(
                realtime(2001L, List.of(blocked(end.plusMinutes(2), end.plusMinutes(62), "OCCUPIED"))),
                realtime(2002L, List.of(blocked(end.plusMinutes(3), end.plusMinutes(63), "OCCUPIED"))),
                realtime(2003L, List.of(blocked(start.minusMinutes(60), start.plusMinutes(1), "OCCUPIED")))));

        AvailableRoomsResult result = service.queryAvailableRooms(STORE_ID, start, 120, null);

        assertEquals(1, result.availableCount());
        assertEquals(2002L, result.rooms().get(0).roomId());
        assertTrue(result.rooms().get(0).available());
        assertEquals("OCCUPIED", findRoom(result, 2001L).reason());
        assertEquals("OCCUPIED", findRoom(result, 2003L).reason());
    }

    @Test
    @DisplayName("queryAvailableRooms：跨夜时段补拉次日房态（2 次批量调用，不逐房）")
    void queryAvailableRoomsCrossMidnightUsesNextDayBatch() {
        LocalDate date = LocalDate.now().plusDays(1);
        LocalDateTime start = date.atTime(23, 0);
        LocalDateTime nextMidnight = date.plusDays(1).atStartOfDay();
        stubOpenStore();
        when(roomReadClient.requirePage(STORE_ID, 1, 50, null, "ENABLED", null))
                .thenReturn(new PageResult<>(List.of(room(2001L, 2, 6)), 1, 1, 50));
        when(bookingClient.requireListRoomRealtime(STORE_ID, date))
                .thenReturn(List.of(realtime(2001L, List.of())));
        when(bookingClient.requireListRoomRealtime(STORE_ID, date.plusDays(1)))
                .thenReturn(List.of(realtime(2001L,
                        List.of(blocked(nextMidnight, nextMidnight.plusMinutes(63), "OCCUPIED")))));

        AvailableRoomsResult result = service.queryAvailableRooms(STORE_ID, start, 120, null);

        assertEquals(0, result.availableCount());
        assertEquals("OCCUPIED", result.rooms().get(0).reason());
        verify(bookingClient).requireListRoomRealtime(STORE_ID, date);
        verify(bookingClient).requireListRoomRealtime(STORE_ID, date.plusDays(1));
    }

    @Test
    @DisplayName("queryAvailableRooms：超过 10 间只返回 10 条（可约优先、按 roomId 升序），availableCount/totalRooms 保留全量")
    void queryAvailableRoomsLimitsToTen() {
        LocalDate date = LocalDate.now().plusDays(1);
        LocalDateTime start = date.atTime(20, 0);
        stubOpenStore();
        List<RoomReadDTO> rooms = new ArrayList<>();
        for (long i = 0; i < 12; i++) {
            rooms.add(room(2001L + i, 2, 6));
        }
        when(roomReadClient.requirePage(STORE_ID, 1, 50, null, "ENABLED", null))
                .thenReturn(new PageResult<>(rooms, 12, 1, 50));
        when(bookingClient.requireListRoomRealtime(STORE_ID, date)).thenReturn(List.of());

        AvailableRoomsResult result = service.queryAvailableRooms(STORE_ID, start, 120, null);

        assertEquals(12, result.totalRooms());
        assertEquals(12, result.availableCount());
        assertEquals(10, result.rooms().size());
        assertEquals(2001L, result.rooms().get(0).roomId());
        assertEquals(2010L, result.rooms().get(9).roomId());
    }

    @Test
    @DisplayName("queryAvailableRooms：门店不存在（Feign 404）→ 40401，不查包厢/房态")
    void queryAvailableRoomsStoreNotFound() {
        LocalDate date = LocalDate.now().plusDays(1);
        LocalDateTime start = date.atTime(20, 0);
        when(storeReadClient.requireById(STORE_ID)).thenThrow(mock(FeignException.NotFound.class));
        assertEquals(ResultCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.queryAvailableRooms(STORE_ID, start, 120, null)).getResultCode());
        verifyNoInteractions(roomReadClient, bookingClient);
    }

    @Test
    @DisplayName("queryAvailableRooms：门店未营业 → 40905，不查包厢/房态")
    void queryAvailableRoomsStoreClosed() {
        LocalDate date = LocalDate.now().plusDays(1);
        LocalDateTime start = date.atTime(20, 0);
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("CLOSED"));
        assertEquals(ResultCode.STORE_NOT_OPEN, assertThrows(BizException.class,
                () -> service.queryAvailableRooms(STORE_ID, start, 120, null)).getResultCode());
        verifyNoInteractions(roomReadClient, bookingClient);
    }

    @Test
    @DisplayName("queryAvailableRooms：参数/时间校验（storeId/startTime/duration/people/过去/today+4）")
    void queryAvailableRoomsRejectsInvalidParams() {
        LocalDate date = LocalDate.now().plusDays(1);
        LocalDateTime start = date.atTime(20, 0);

        assertParamError(() -> service.queryAvailableRooms(null, start, 120, null), "门店ID必须为正整数");
        assertParamError(() -> service.queryAvailableRooms(0L, start, 120, null), "门店ID必须为正整数");
        assertParamError(() -> service.queryAvailableRooms(STORE_ID, null, 120, null), "开始时间不能为空");
        assertParamError(() -> service.queryAvailableRooms(STORE_ID, start.plusSeconds(30), 120, null),
                "开始时间必须为整分钟");
        assertParamError(() -> service.queryAvailableRooms(STORE_ID, start, 0, null), "时长必须为 1~480 分钟");
        assertParamError(() -> service.queryAvailableRooms(STORE_ID, start, 481, null), "时长必须为 1~480 分钟");
        assertParamError(() -> service.queryAvailableRooms(STORE_ID, start, 120, 0), "人数必须为正整数");

        BizException past = assertThrows(BizException.class, () -> service.queryAvailableRooms(
                STORE_ID, LocalDateTime.now().minusDays(1).withSecond(0).withNano(0), 120, null));
        assertEquals(ResultCode.BOOKING_START_IN_PAST, past.getResultCode());

        BizException tooFar = assertThrows(BizException.class, () -> service.queryAvailableRooms(
                STORE_ID, LocalDate.now().plusDays(5).atTime(20, 0), 120, null));
        assertEquals(ResultCode.PARAM_ERROR, tooFar.getResultCode());

        verifyNoInteractions(storeReadClient, roomReadClient, bookingClient);
    }

    // ==================== queryPackages（合并 storeId?/roomTypeId?，按时长升序） ====================

    @Test
    @DisplayName("queryPackages：不传参数返回全部在售套餐，按 durationMinutes 升序；storeName 为 null")
    void queryPackagesAllSortedByDurationAsc() {
        when(setMealReadClient.requireList(null, "ON_SALE")).thenReturn(List.of(
                new SetMealReadDTO(3L, "4小时套餐", 9900L, 240, "ON_SALE", List.of(3001L)),
                new SetMealReadDTO(1L, "2小时套餐", 5900L, 120, "ON_SALE", List.of(3001L, 3002L)),
                new SetMealReadDTO(2L, "3小时套餐", 7900L, 180, "ON_SALE", List.of(3002L)),
                new SetMealReadDTO(4L, "下架套餐", 4900L, 60, "OFF_SALE", List.of(3001L))));

        PackageListResult result = service.queryPackages(null, null);

        assertNull(result.error());
        assertNull(result.storeName());
        assertEquals(3, result.packages().size());
        assertEquals(List.of("2小时套餐", "3小时套餐", "4小时套餐"),
                result.packages().stream().map(PackageItem::name).toList());
        assertEquals(List.of(120, 180, 240),
                result.packages().stream().map(PackageItem::durationMinutes).toList());
        PackageItem first = result.packages().get(0);
        assertEquals(1L, first.id());
        assertEquals(5900L, first.priceAmount());
        assertEquals(List.of("3001", "3002"), first.roomTypeIds());
        assertEquals(3, result.toAttachment().getTotal());
        assertNull(result.toAttachment().getStoreName());
        verify(roomReadClient, never()).requirePage(any(), anyInt(), anyInt(), any(), any(), any());
    }

    @Test
    @DisplayName("queryPackages：传 storeId 按该店启用包厢房型过滤并带 storeName；storeId+roomTypeId 求交集；roomTypeId 单独过滤")
    void queryPackagesStoreAndRoomTypeFilters() {
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("OPEN"));
        when(roomReadClient.requirePage(STORE_ID, 1, 50, null, "ENABLED", null))
                .thenReturn(new PageResult<>(List.of(
                        room(2001L, 2, 4),
                        new RoomReadDTO(2002L, STORE_ID, 3002L, "V02", "ENABLED", "中包", 7, 4, 7)), 2, 1, 50));
        when(setMealReadClient.requireList(null, "ON_SALE")).thenReturn(List.of(
                new SetMealReadDTO(1L, "2小时套餐", 5900L, 120, "ON_SALE", List.of(3001L)),
                new SetMealReadDTO(2L, "3小时套餐", 7900L, 180, "ON_SALE", List.of(3003L)),
                new SetMealReadDTO(3L, "4小时套餐", 9900L, 240, "ON_SALE", List.of(3002L))));

        PackageListResult byStore = service.queryPackages(STORE_ID, null);
        assertEquals("测试门店", byStore.storeName());
        assertEquals(List.of(1L, 3L), byStore.packages().stream().map(PackageItem::id).toList());
        assertEquals(2, byStore.toAttachment().getTotal());
        assertEquals("测试门店", byStore.toAttachment().getStoreName());

        PackageListResult byStoreAndType = service.queryPackages(STORE_ID, 3002L);
        assertEquals(List.of(3L), byStoreAndType.packages().stream().map(PackageItem::id).toList());

        PackageListResult byTypeOnly = service.queryPackages(null, 3003L);
        assertNull(byTypeOnly.storeName());
        assertEquals(List.of(2L), byTypeOnly.packages().stream().map(PackageItem::id).toList());

        assertParamError(() -> service.queryPackages(0L, null), "门店ID必须为正整数");
        assertParamError(() -> service.queryPackages(null, 0L), "房型ID必须为正整数");

        when(storeReadClient.requireById(9999L)).thenThrow(mock(FeignException.NotFound.class));
        assertEquals(ResultCode.NOT_FOUND, assertThrows(BizException.class,
                () -> service.queryPackages(9999L, null)).getResultCode());
    }

    // ==================== precheckBooking ====================

    @Test
    @DisplayName("precheckBooking：校验登录/参数后委托 BookingClient.requirePrecheck，构造内部请求正确")
    void precheckBookingDelegatesToBookingClient() {
        LocalDateTime start = LocalDate.now().plusDays(1).atTime(20, 0);
        BookingPrecheckVO expected = BookingPrecheckVO.builder()
                .storeName("测试门店").roomName("V01").roomTypeName("小包").setMealName("测试套餐")
                .startTime(start).endTime(start.plusMinutes(120)).durationMinutes(120).payableAmount(12800L)
                .build();
        when(bookingClient.requirePrecheck(any(InternalAiBookingCreateRequest.class))).thenReturn(expected);

        BookingPrecheckVO result = service.precheckBooking(CUSTOMER_ID, 2001L, 4001L, start);

        assertNotNull(result);
        ArgumentCaptor<InternalAiBookingCreateRequest> captor =
                ArgumentCaptor.forClass(InternalAiBookingCreateRequest.class);
        verify(bookingClient).requirePrecheck(captor.capture());
        assertEquals(CUSTOMER_ID, captor.getValue().getCustomerId());
        assertEquals("2001", captor.getValue().getRoomId());
        assertEquals("4001", captor.getValue().getSetMealId());
        assertEquals(start, captor.getValue().getStartTime());

        assertEquals(ResultCode.UNAUTHORIZED, assertThrows(BizException.class,
                () -> service.precheckBooking(null, 2001L, 4001L, start)).getResultCode());
        assertParamError(() -> service.precheckBooking(CUSTOMER_ID, 0L, 4001L, start), "包厢ID必须为正整数");
        assertParamError(() -> service.precheckBooking(CUSTOMER_ID, 2001L, 0L, start), "套餐ID必须为正整数");
        assertParamError(() -> service.precheckBooking(CUSTOMER_ID, 2001L, 4001L, null), "开始时间不能为空");
    }

    // ==================== getBookingDetail ====================

    @Test
    @DisplayName("getBookingDetail：传 bookingId 查单条并映射精简字段（payableAmount=packagePrice）")
    void getBookingDetailSingleMapsFields() {
        BookingVO vo = bookingVO(9001L, 7001L);
        when(bookingClient.requireGetMyBooking(9001L, CUSTOMER_ID)).thenReturn(vo);

        BookingDetailResult result = service.getBookingDetail(CUSTOMER_ID, 9001L, null, null);

        assertNull(result.error());
        assertEquals(1, result.total());
        assertEquals(1, result.bookings().size());
        BookingItem item = result.bookings().get(0);
        assertEquals(9001L, item.bookingId());
        assertEquals("BK9001", item.bookingNo());
        assertEquals("测试门店", item.storeName());
        assertEquals("V01", item.roomName());
        assertEquals("小包", item.roomTypeName());
        assertEquals("测试套餐", item.setMealName());
        assertEquals(vo.getStartTime(), item.startTime());
        assertEquals(vo.getEndTime(), item.endTime());
        assertEquals("PENDING_PAYMENT", item.bookingStatus());
        assertEquals("PENDING_PAYMENT", item.paymentStatus());
        assertEquals(12800L, item.payableAmount());
        assertEquals(vo.getExpiresAt(), item.expiresAt());
        verify(bookingClient, never()).requireListMyBookings(anyLong(), any(), any());
        assertEquals("BOOKINGS", result.toAttachment().getType());
    }

    @Test
    @DisplayName("getBookingDetail：不传 bookingId 返回最近 5 条（pageMyBookings(1,5,null)）")
    void getBookingDetailRecentListLimitedToFive() {
        List<BookingVO> records = new ArrayList<>();
        for (long i = 1; i <= 6; i++) {
            records.add(bookingVO(9000L + i, CUSTOMER_ID));
        }
        when(bookingClient.requireListMyBookings(CUSTOMER_ID, null, 5))
                .thenReturn(new PageResult<>(records, 6, 1, 5));

        BookingDetailResult result = service.getBookingDetail(CUSTOMER_ID, null, null, null);

        assertNull(result.error());
        assertEquals(5, result.bookings().size());
        assertEquals(6, result.total());
        assertEquals(9001L, result.bookings().get(0).bookingId());
        verify(bookingClient).requireListMyBookings(CUSTOMER_ID, null, 5);
    }

    @Test
    @DisplayName("getBookingDetail：status 透传、limit 默认5/最大10、非法 status/limit 40001")
    void getBookingDetailStatusAndLimitRules() {
        when(bookingClient.requireListMyBookings(CUSTOMER_ID, "PENDING_PAYMENT", 8))
                .thenReturn(new PageResult<>(List.of(bookingVO(9001L, CUSTOMER_ID)), 1, 1, 8));
        BookingDetailResult byStatus = service.getBookingDetail(CUSTOMER_ID, null, "PENDING_PAYMENT", 8);
        assertEquals(1, byStatus.bookings().size());
        verify(bookingClient).requireListMyBookings(CUSTOMER_ID, "PENDING_PAYMENT", 8);

        when(bookingClient.requireListMyBookings(CUSTOMER_ID, null, 10))
                .thenReturn(new PageResult<>(List.of(), 0, 1, 10));
        service.getBookingDetail(CUSTOMER_ID, null, "  ", 50);
        verify(bookingClient).requireListMyBookings(CUSTOMER_ID, null, 10);

        assertParamError(() -> service.getBookingDetail(CUSTOMER_ID, null, "BAD_STATUS", null), "预约状态不合法");
        assertParamError(() -> service.getBookingDetail(CUSTOMER_ID, null, null, 0), "limit 必须为正整数");
    }

    @Test
    @DisplayName("getBookingDetail：他人预约 40302 原样抛出；非法 bookingId 40001")
    void getBookingDetailOwnershipAndInvalidId() {
        when(bookingClient.requireGetMyBooking(9001L, CUSTOMER_ID))
                .thenThrow(new BizException(ResultCode.DATA_SCOPE_DENIED));

        BizException denied = assertThrows(BizException.class,
                () -> service.getBookingDetail(CUSTOMER_ID, 9001L, null, null));
        assertEquals(ResultCode.DATA_SCOPE_DENIED, denied.getResultCode());

        assertParamError(() -> service.getBookingDetail(CUSTOMER_ID, 0L, null, null), "预约ID必须为正整数");
    }

    // ==================== helpers ====================

    private void stubOpenStore() {
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("OPEN"));
    }

    private static StoreReadDTO store(String status) {
        return new StoreReadDTO(STORE_ID, "测试门店", "杭州市", "西湖区", "测试路1号", "0571-00000000",
                status, LocalTime.of(10, 0), LocalTime.of(2, 0));
    }

    private static RoomReadDTO room(long id, int minCapacity, int maxCapacity) {
        return new RoomReadDTO(id, STORE_ID, ROOM_TYPE_ID, "V" + id, "ENABLED", "小包", maxCapacity,
                minCapacity, maxCapacity);
    }

    private static BlockedIntervalVO blocked(LocalDateTime start, LocalDateTime end, String reason) {
        BlockedIntervalVO vo = new BlockedIntervalVO();
        vo.setStartTime(start);
        vo.setEndTime(end);
        vo.setReason(reason);
        return vo;
    }

    private static RoomRealtimeVO realtime(long roomId, List<BlockedIntervalVO> blocked) {
        RoomRealtimeVO vo = new RoomRealtimeVO();
        vo.setRoomId(roomId);
        vo.setBlockedIntervals(blocked);
        return vo;
    }

    private static AvailableRoomItem findRoom(AvailableRoomsResult result, long roomId) {
        return result.rooms().stream().filter(r -> r.roomId().equals(roomId)).findFirst().orElseThrow();
    }

    private static BookingVO bookingVO(long bookingId, long customerId) {
        BookingVO vo = new BookingVO();
        vo.setBookingId(bookingId);
        vo.setBookingNo("BK" + bookingId);
        vo.setCustomerId(customerId);
        vo.setStoreName("测试门店");
        vo.setRoomName("V01");
        vo.setRoomTypeName("小包");
        vo.setSetMealName("测试套餐");
        LocalDateTime start = LocalDate.now().plusDays(1).atTime(20, 0);
        vo.setStartTime(start);
        vo.setEndTime(start.plusMinutes(120));
        vo.setBookingStatus("PENDING_PAYMENT");
        vo.setPaymentStatus("PENDING_PAYMENT");
        vo.setPackagePrice(12800L);
        vo.setExpiresAt(LocalDateTime.now().plusMinutes(15));
        return vo;
    }

    private static void assertParamError(Runnable action, String expectedMessage) {
        BizException ex = assertThrows(BizException.class, action::run);
        assertEquals(ResultCode.PARAM_ERROR, ex.getResultCode());
        assertEquals(expectedMessage, ex.getMessage());
    }
}
