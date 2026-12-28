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
import com.ktv.ai.model.record.tool.StoreRoomItem;
import com.ktv.ai.model.record.tool.StoreRoomsResult;
import com.ktv.ai.model.record.tool.StoreSearchItem;
import com.ktv.ai.model.record.tool.StoreSearchResult;
import com.ktv.ai.model.vo.client.BlockedIntervalVO;
import com.ktv.ai.model.vo.client.BookingPrecheckVO;
import com.ktv.ai.model.vo.client.BookingVO;
import com.ktv.ai.service.AiQueryService;
import com.ktv.ai.util.RoomAvailabilityChecker;
import com.ktv.ai.util.StoreNameMatcher;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import feign.FeignException;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.ktv.common.constant.BookingConstant.BOOKING_STATUS_WHITELIST;
import static com.ktv.common.constant.BookingConstant.MAX_BOOKING_DAYS_AHEAD;
import static com.ktv.common.constant.BookingConstant.MAX_QUERY_DURATION_MINUTES;
import static com.ktv.common.constant.BookingConstant.ROOM_ENABLED;
import static com.ktv.common.constant.BookingConstant.SET_MEAL_ON_SALE;
import static com.ktv.common.constant.BookingConstant.STORE_STATUS_OPEN;

/**
 * AI 只读聚合实现：门店/包厢/套餐/可约/本人预约查询与预检报价。
 *
 * <p>可约判断一次批量取全店房态（禁止逐房查详情），用 {@link RoomAvailabilityChecker} 按冲突 SQL 同口径判断，
 * 并复用 3 分钟清洁缓冲、营业时间、过去时间、today+4 上限语义；全程只读，不写库、不占座、不发 MQ。
 */
@Service
@RequiredArgsConstructor
public class AiQueryServiceImpl implements AiQueryService {

    private static final int MAX_STORE_PAGE_SIZE = 50;
    /** 门店名模糊兜底：最多返回候选数 */
    private static final int MAX_STORE_CANDIDATES = 3;
    /** 门店名模糊兜底：候选最低相似度阈值 */
    private static final int FUZZY_SCORE_THRESHOLD = 50;
    /** 门店名模糊兜底：候选提示（仅给模型，附件 hint 仍恒 null） */
    static final String CANDIDATE_HINT =
            "未找到完全匹配的门店，以下是最接近的候选门店，请结合门店全名确认是否为目标门店，不要臆测。";
    /** 门店名模糊兜底：无候选时的空结果提示（仅给模型，不进附件） */
    private static final String EMPTY_STORE_HINT =
            "未查到匹配门店：请如实告知用户并请其核对门店名或提供城市/关键字；不要改用无筛选条件查询列出全部门店，也不要断定门店不存在或未营业。";
    private static final int MAX_ROOM_PAGE_SIZE = 50;
    private static final int MAX_LIST_ROOM_RESULTS = 20;
    private static final int MAX_ROOM_RESULTS = 10;
    private static final int MAX_PACKAGE_RESULTS = 20;
    private static final int MAX_RECENT_BOOKINGS = 5;
    private static final int MAX_BOOKING_LIMIT = 10;

    private final StoreReadClient storeReadClient;
    private final RoomReadClient roomReadClient;
    private final SetMealReadClient setMealReadClient;
    private final BookingClient bookingClient;

    // ===========================================================================
    // 一级方法：按业务流（门店 → 包厢 → 可约 → 套餐 → 预检 → 我的预约）
    // ===========================================================================

    /**
     * 查询营业中门店：内部一次拉 50 条并全部返回；total/truncated/hint 仅给模型（附件 hint 恒 null）。
     * keyword 非空且首次 LIKE 为空时做确定性模糊兜底，无候选按空结果返回。
     */
    @Override
    public StoreSearchResult searchStores(String city, String keyword) {
        String cityNorm = blankToNull(city);
        String keywordNorm = blankToNull(keyword);
        // 内部一次拉 50 条（当前 23 家全部返回）；total/truncated/hint 仅给模型
        PageResult<StoreReadDTO> page = storeReadClient.requirePage(
                1, MAX_STORE_PAGE_SIZE, cityNorm, STORE_STATUS_OPEN, keywordNorm);
        List<StoreSearchItem> stores = toStoreItems(page);
        List<StoreSearchItem> candidates = findFuzzyCandidates(stores, cityNorm, keywordNorm);
        if (!candidates.isEmpty()) {
            return new StoreSearchResult(candidates, candidates.size(), false, CANDIDATE_HINT, null);
        }
        return buildStoreSearchResult(page, stores);
    }

    /** 查询门店包厢列表：门店须营业中，可按房型过滤，最多返回 20 间。 */
    @Override
    public StoreRoomsResult listStoreRooms(Long storeId, Long roomTypeId) {
        requirePositiveId(storeId, "门店ID");
        if (roomTypeId != null) {
            requirePositiveId(roomTypeId, "房型ID");
        }
        StoreReadDTO store = getOpenStore(storeId);
        List<StoreRoomItem> rooms = listRoomsOfStore(storeId, roomTypeId);
        return new StoreRoomsResult(storeId, store.getName(), store.getOpenTime(), store.getCloseTime(), rooms, null);
    }

    /** 查询某门店指定开始时间/时长/人数下各包厢是否可约（可约优先、最多 10 条，只读不占座）。 */
    @Override
    public AvailableRoomsResult queryAvailableRooms(Long storeId, LocalDateTime startTime,
                                                    int durationMinutes, Integer people) {
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        LocalDateTime endTime = checkQueryTime(storeId, startTime, durationMinutes, people, now);
        StoreReadDTO store = getOpenStore(storeId);
        List<RoomReadDTO> rooms = loadEnabledRooms(storeId, people);
        Map<Long, List<BlockedIntervalVO>> blockedByRoom = loadBlockedIntervals(
                storeId, startTime.toLocalDate(), endTime, now.toLocalDate().plusDays(MAX_BOOKING_DAYS_AHEAD));
        List<AvailableRoomItem> evaluated = evaluateRooms(rooms, blockedByRoom, startTime, endTime);
        int availableCount = (int) evaluated.stream().filter(AvailableRoomItem::available).count();
        return new AvailableRoomsResult(store.getName(), startTime, endTime, durationMinutes,
                rooms.size(), availableCount, topAvailable(evaluated), null);
    }

    /** 查询在售套餐：按门店与房型可选过滤（交集），按 durationMinutes 升序，最多 20 条。 */
    @Override
    public PackageListResult queryPackages(Long storeId, Long roomTypeId) {
        if (storeId != null) {
            requirePositiveId(storeId, "门店ID");
        }
        if (roomTypeId != null) {
            requirePositiveId(roomTypeId, "房型ID");
        }
        String storeName = storeId == null ? null : requireStore(storeId).getName();
        return new PackageListResult(storeName, filterPackages(allowedRoomTypeIds(storeId, roomTypeId)), null);
    }

    /** 只读预检/报价：校验登录与参数后委托 transaction-service 内部预检接口（不写库/不占座/不发 MQ）。 */
    @Override
    public BookingPrecheckVO precheckBooking(Long customerId, Long roomId, Long setMealId, LocalDateTime startTime) {
        if (customerId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        requirePositiveId(roomId, "包厢ID");
        requirePositiveId(setMealId, "套餐ID");
        if (startTime == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "开始时间不能为空");
        }
        InternalAiBookingCreateRequest request = new InternalAiBookingCreateRequest(
                customerId, String.valueOf(roomId), String.valueOf(setMealId), startTime);
        return bookingClient.requirePrecheck(request);
    }

    /** 查询本人预约：传 bookingId 查单条（归属校验）；否则按 status/limit（默认 5，最大 10）分页。 */
    @Override
    public BookingDetailResult getBookingDetail(Long customerId, Long bookingId, String status, Integer limit) {
        if (customerId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        if (bookingId != null) {
            return getBookingById(customerId, bookingId);
        }
        return listMyBookings(customerId, status, limit);
    }

    // ===========================================================================
    // 二级方法：一级方法的内部实现，按所属一级方法分组；共用方法放在最先使用它的一级方法下
    // ===========================================================================

    // ------------------------------ searchStores ------------------------------

    private static List<StoreSearchItem> toStoreItems(PageResult<StoreReadDTO> page) {
        List<StoreReadDTO> records = page == null || page.getRecords() == null ? List.of() : page.getRecords();
        return records.stream()
                .filter(Objects::nonNull)
                .filter(store -> STORE_STATUS_OPEN.equals(store.getStatus()))
                .map(AiQueryServiceImpl::toStoreItem)
                .toList();
    }

    /** keyword 非空且首次 LIKE 为空时做确定性模糊兜底；city 无效（该 city 下无营业门店）则忽略 city 再兜底一次。 */
    private List<StoreSearchItem> findFuzzyCandidates(List<StoreSearchItem> stores,
                                                      String city, String keyword) {
        if (!stores.isEmpty() || keyword == null) {
            return List.of();
        }
        FuzzyStoreResult fuzzy = fuzzyStoreCandidates(city, keyword);
        List<StoreSearchItem> candidates = fuzzy.getCandidates();
        if (candidates.isEmpty() && city != null && fuzzy.getOpenStoreCount() == 0) {
            candidates = fuzzyStoreCandidates(null, keyword).getCandidates();
        }
        return candidates;
    }

    /** 首次查询有结果/无候选时的返回：total/truncated/hint 仅给模型，空结果给重查提示。 */
    private static StoreSearchResult buildStoreSearchResult(PageResult<StoreReadDTO> page,
                                                            List<StoreSearchItem> stores) {
        int total = page == null ? stores.size() : (int) Math.max(page.getTotal(), stores.size());
        boolean truncated = total > stores.size();
        String hint = truncated
                ? "结果超过 " + MAX_STORE_PAGE_SIZE + " 家未完全返回：请提供城市或门店名称关键字重新调用 searchStores，不要断定门店不存在或未营业。"
                : (stores.isEmpty() ? EMPTY_STORE_HINT : null);
        return new StoreSearchResult(stores, total, truncated, hint, null);
    }

    private static StoreSearchItem toStoreItem(StoreReadDTO store) {
        return new StoreSearchItem(
                store.getId(), store.getName(), store.getCity(), store.getDistrict(),
                store.getAddress(), store.getContactNumber(), store.getOpenTime(), store.getCloseTime(),
                store.getStatus());
    }

    /**
     * 门店名模糊兜底：再拉一次 {@code requirePage(1,50,city,OPEN,null)}（保留 city 过滤），
     * 用 {@link StoreNameMatcher} 打分（阈值 ≥50，分数降序 + storeId 升序，最多 3 家）；
     * 同时返回该 city 下营业门店总数，供调用方判断 city 是否为有效城市名。
     */
    private FuzzyStoreResult fuzzyStoreCandidates(String city, String keyword) {
        PageResult<StoreReadDTO> page = storeReadClient.requirePage(
                1, MAX_STORE_PAGE_SIZE, city, STORE_STATUS_OPEN, null);
        List<StoreReadDTO> records = page == null || page.getRecords() == null ? List.of() : page.getRecords();
        List<StoreReadDTO> openStores = records.stream()
                .filter(store -> store != null && STORE_STATUS_OPEN.equals(store.getStatus()) && store.getName() != null)
                .toList();
        List<ScoredStore> scored = new ArrayList<>();
        for (StoreReadDTO store : openStores) {
            int score = StoreNameMatcher.similarityScore(keyword, store.getName());
            if (score >= FUZZY_SCORE_THRESHOLD) {
                scored.add(new ScoredStore(toStoreItem(store), score));
            }
        }
        List<StoreSearchItem> candidates = scored.stream()
                .sorted(Comparator.comparingInt(ScoredStore::getScore).reversed()
                        .thenComparing(s -> s.getItem().id(), Comparator.nullsLast(Long::compareTo)))
                .limit(MAX_STORE_CANDIDATES)
                .map(ScoredStore::getItem)
                .toList();
        // 该 city 下营业门店总数（为 0 说明 city 不是有效城市名，调用方会忽略 city 再兜底一次）
        int openStoreCount = Math.max(openStores.size(), page == null ? 0 : (int) page.getTotal());
        return new FuzzyStoreResult(candidates, openStoreCount);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    // ------------------------------ listStoreRooms ------------------------------

    /** 门店启用包厢列表（可按房型过滤），最多 20 间。 */
    private List<StoreRoomItem> listRoomsOfStore(Long storeId, Long roomTypeId) {
        return loadEnabledRooms(storeId, null).stream()
                .filter(room -> roomTypeId == null || roomTypeId.equals(room.getRoomTypeId()))
                .limit(MAX_LIST_ROOM_RESULTS)
                .map(room -> new StoreRoomItem(
                        room.getId(), room.getName(), room.getRoomTypeId(), room.getRoomTypeName(),
                        room.getMinCapacity(), room.getMaxCapacity(), room.getStatus()))
                .toList();
    }

    private StoreReadDTO requireStore(Long storeId) {
        StoreReadDTO store;
        try {
            store = storeReadClient.requireById(storeId);
        } catch (FeignException.NotFound ex) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (store == null) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        return store;
    }

    private StoreReadDTO getOpenStore(Long storeId) {
        StoreReadDTO store = requireStore(storeId);
        if (!STORE_STATUS_OPEN.equals(store.getStatus())) {
            throw new BizException(ResultCode.STORE_NOT_OPEN);
        }
        return store;
    }

    /** 一次拉取门店启用包厢（上限 50，可带容量过滤），不逐房查询。 */
    private List<RoomReadDTO> loadEnabledRooms(Long storeId, Integer people) {
        PageResult<RoomReadDTO> roomPage = roomReadClient.requirePage(
                storeId, 1, MAX_ROOM_PAGE_SIZE, null, ROOM_ENABLED, people);
        return roomPage == null || roomPage.getRecords() == null ? List.of()
                : roomPage.getRecords().stream()
                .filter(Objects::nonNull)
                .filter(room -> ROOM_ENABLED.equals(room.getStatus()))
                .toList();
    }

    private static void requirePositiveId(Long value, String fieldName) {
        if (value == null || value <= 0) {
            throw new BizException(ResultCode.PARAM_ERROR, fieldName + "必须为正整数");
        }
    }

    // ------------------------------ queryAvailableRooms ------------------------------

    /** 校验开始时间/时长/人数（与下单 checkStartTime 同一口径），返回结束时间。 */
    private static LocalDateTime checkQueryTime(Long storeId, LocalDateTime startTime,
                                                int durationMinutes, Integer people, LocalDateTime now) {
        requirePositiveId(storeId, "门店ID");
        if (startTime == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "开始时间不能为空");
        }
        if (startTime.getSecond() != 0 || startTime.getNano() != 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "开始时间必须为整分钟");
        }
        if (durationMinutes <= 0 || durationMinutes > MAX_QUERY_DURATION_MINUTES) {
            throw new BizException(ResultCode.PARAM_ERROR, "时长必须为 1~" + MAX_QUERY_DURATION_MINUTES + " 分钟");
        }
        if (people != null && people <= 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "人数必须为正整数");
        }
        if (startTime.isBefore(now)) {
            throw new BizException(ResultCode.BOOKING_START_IN_PAST);
        }
        if (startTime.toLocalDate().isAfter(now.toLocalDate().plusDays(MAX_BOOKING_DAYS_AHEAD))) {
            throw new BizException(ResultCode.PARAM_ERROR);
        }
        return startTime.plusMinutes(durationMinutes);
    }

    /** 一次批量取当日全店房态；跨夜时段补拉次日时间轴（仍在 today+4 内时）。 */
    private Map<Long, List<BlockedIntervalVO>> loadBlockedIntervals(Long storeId, LocalDate date,
                                                                    LocalDateTime endTime, LocalDate maxDate) {
        Map<Long, List<BlockedIntervalVO>> blockedByRoom = new HashMap<>();
        RoomAvailabilityChecker.collectBlockedIntervals(blockedByRoom,
                bookingClient.requireListRoomRealtime(storeId, date));
        if (endTime.toLocalDate().isAfter(date) && !date.plusDays(1).isAfter(maxDate)) {
            RoomAvailabilityChecker.collectBlockedIntervals(blockedByRoom,
                    bookingClient.requireListRoomRealtime(storeId, date.plusDays(1)));
        }
        return blockedByRoom;
    }

    /** 逐房判断可约（可约判定口径见 {@link RoomAvailabilityChecker#unavailableReason}）。 */
    private static List<AvailableRoomItem> evaluateRooms(List<RoomReadDTO> rooms,
                                                         Map<Long, List<BlockedIntervalVO>> blockedByRoom,
                                                         LocalDateTime startTime,
                                                         LocalDateTime endTime) {
        List<AvailableRoomItem> evaluated = new ArrayList<>();
        for (RoomReadDTO room : rooms) {
            String reason = RoomAvailabilityChecker.unavailableReason(
                    blockedByRoom.getOrDefault(room.getId(), List.of()), startTime, endTime);
            evaluated.add(new AvailableRoomItem(
                    room.getId(), room.getName(), room.getRoomTypeId(), room.getRoomTypeName(),
                    room.getMinCapacity(), room.getMaxCapacity(), reason == null, reason));
        }
        return evaluated;
    }

    /** 可约优先，其次按 roomId 升序，最多返回 10 条。 */
    private static List<AvailableRoomItem> topAvailable(List<AvailableRoomItem> evaluated) {
        return evaluated.stream()
                .sorted(Comparator.comparing(AvailableRoomItem::available).reversed()
                        .thenComparing(AvailableRoomItem::roomId))
                .limit(MAX_ROOM_RESULTS)
                .toList();
    }

    // ------------------------------ queryPackages ------------------------------

    /** 套餐允许的房型集合：给门店则取该店启用房型（可与 roomTypeId 求交集）；只给房型则单元素；都不给则 null 表示不过滤。 */
    private Set<Long> allowedRoomTypeIds(Long storeId, Long roomTypeId) {
        if (storeId != null) {
            return allowedRoomTypesOfStore(storeId, roomTypeId);
        }
        return roomTypeId == null ? null : Set.of(roomTypeId);
    }

    /** 该店启用包厢的房型去重集合；同时指定 roomTypeId 时再求交集（空集合表示无可用套餐）。 */
    private Set<Long> allowedRoomTypesOfStore(Long storeId, Long roomTypeId) {
        Set<Long> storeRoomTypeIds = new LinkedHashSet<>();
        for (RoomReadDTO room : loadEnabledRooms(storeId, null)) {
            if (room.getRoomTypeId() != null) {
                storeRoomTypeIds.add(room.getRoomTypeId());
            }
        }
        if (roomTypeId != null) {
            storeRoomTypeIds.retainAll(Set.of(roomTypeId));
        }
        return storeRoomTypeIds;
    }

    /** 在售套餐按允许房型过滤（null 表示不过滤），按 durationMinutes/价格/id 升序，最多 20 条。 */
    private List<PackageItem> filterPackages(Set<Long> allowedRoomTypeIds) {
        if (allowedRoomTypeIds != null && allowedRoomTypeIds.isEmpty()) {
            return List.of();
        }
        return loadOnSalePackages().stream()
                .filter(meal -> allowedRoomTypeIds == null
                        || (meal.getRoomTypeIds() != null
                        && meal.getRoomTypeIds().stream().anyMatch(allowedRoomTypeIds::contains)))
                .sorted(Comparator
                        .comparing((SetMealReadDTO m) -> m.getDurationMinutes() == null ? Integer.MAX_VALUE : m.getDurationMinutes())
                        .thenComparing(m -> m.getPriceAmount() == null ? Long.MAX_VALUE : m.getPriceAmount())
                        .thenComparing(m -> m.getId() == null ? Long.MAX_VALUE : m.getId()))
                .limit(MAX_PACKAGE_RESULTS)
                .map(AiQueryServiceImpl::toPackageItem)
                .toList();
    }

    private List<SetMealReadDTO> loadOnSalePackages() {
        List<SetMealReadDTO> list = setMealReadClient.requireList(null, SET_MEAL_ON_SALE);
        return (list == null ? List.<SetMealReadDTO>of() : list).stream()
                .filter(Objects::nonNull)
                .filter(meal -> SET_MEAL_ON_SALE.equals(meal.getStatus()))
                .toList();
    }

    private static PackageItem toPackageItem(SetMealReadDTO meal) {
        return new PackageItem(
                meal.getId(), meal.getName(), meal.getPriceAmount(), meal.getDurationMinutes(),
                meal.getRoomTypeIds() == null ? List.of()
                        : meal.getRoomTypeIds().stream().filter(Objects::nonNull)
                        .map(String::valueOf).toList());
    }

    // ------------------------------ getBookingDetail ------------------------------

    /** 单条预约（只能查本人，归属/不存在由内部接口抛 40302/40401）。 */
    private BookingDetailResult getBookingById(Long customerId, Long bookingId) {
        if (bookingId <= 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "预约ID必须为正整数");
        }
        BookingVO booking = bookingClient.requireGetMyBooking(bookingId, customerId);
        return new BookingDetailResult(List.of(toBookingItem(booking)), 1, null);
    }

    /** 本人预约列表：校验状态与 limit（默认 5、最大 10），映射精简字段。 */
    private BookingDetailResult listMyBookings(Long customerId, String status, Integer limit) {
        String normalizedStatus = blankToNull(status);
        if (normalizedStatus != null && !BOOKING_STATUS_WHITELIST.contains(normalizedStatus)) {
            throw new BizException(ResultCode.PARAM_ERROR, "预约状态不合法");
        }
        int requested = limit == null ? MAX_RECENT_BOOKINGS : limit;
        if (requested <= 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "limit 必须为正整数");
        }
        int effectiveLimit = Math.min(requested, MAX_BOOKING_LIMIT);
        PageResult<BookingVO> page = bookingClient.requireListMyBookings(customerId, normalizedStatus, effectiveLimit);
        List<BookingVO> records = page == null || page.getRecords() == null ? List.of() : page.getRecords();
        int total = page == null ? records.size() : (int) Math.max(page.getTotal(), records.size());
        List<BookingItem> items = records.stream()
                .filter(Objects::nonNull)
                .limit(effectiveLimit)
                .map(AiQueryServiceImpl::toBookingItem)
                .toList();
        return new BookingDetailResult(items, total, null);
    }

    private static BookingItem toBookingItem(BookingVO booking) {
        return new BookingItem(
                booking.getBookingId(), booking.getBookingNo(), booking.getStoreName(),
                booking.getRoomName(), booking.getRoomTypeName(), booking.getSetMealName(),
                booking.getStartTime(), booking.getEndTime(), booking.getBookingStatus(),
                booking.getPaymentStatus(),
                // 系统无折扣：应付金额 = 套餐价（整数分）
                booking.getPackagePrice(),
                booking.getExpiresAt());
    }

    // ------------------------------ 内部类型 ------------------------------

    @Getter
    @AllArgsConstructor
    private static class ScoredStore {
        private final StoreSearchItem item;
        private final int score;
    }

    @Getter
    @AllArgsConstructor
    private static class FuzzyStoreResult {
        private final List<StoreSearchItem> candidates;
        private final int openStoreCount;
    }
}
