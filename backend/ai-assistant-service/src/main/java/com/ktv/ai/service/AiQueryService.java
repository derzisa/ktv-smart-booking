package com.ktv.ai.service;

import com.ktv.ai.model.record.tool.AvailableRoomsResult;
import com.ktv.ai.model.record.tool.BookingDetailResult;
import com.ktv.ai.model.record.tool.PackageListResult;
import com.ktv.ai.model.record.tool.StoreRoomsResult;
import com.ktv.ai.model.record.tool.StoreSearchResult;
import com.ktv.ai.model.vo.client.BookingPrecheckVO;

import java.time.LocalDateTime;

/**
 * AI 智能预约助手只读聚合服务（对应 5 个只读工具）。
 *
 * <p>只查不改：不写库、不占座、不发 MQ；业务异常抛 {@code BizException}，由工具层统一转结构化 error。
 */
public interface AiQueryService {

    /** 查询营业中门店（内部一次拉取 50 条并全部返回；total/truncated/hint 仅给模型）。 */
    StoreSearchResult searchStores(String city, String keyword);

    /** 查询门店包厢列表（可选按房型过滤，不需要时间/人数）。 */
    StoreRoomsResult listStoreRooms(Long storeId, Long roomTypeId);

    /** 查询指定门店在某时段的可约包厢（批量房态，可约优先，最多 10 间）。 */
    AvailableRoomsResult queryAvailableRooms(Long storeId, LocalDateTime startTime, int durationMinutes, Integer people);

    /** 查询在售套餐（可按门店与房型可选过滤，按 durationMinutes 升序）。 */
    PackageListResult queryPackages(Long storeId, Long roomTypeId);

    /** 只读预检/报价（供 prepareBooking 复用）：委托 transaction-service 内部预检接口，不写库/不占座/不发 MQ。 */
    BookingPrecheckVO precheckBooking(Long customerId, Long roomId, Long setMealId, LocalDateTime startTime);

    /** 查询本人预约：传 bookingId 查单条（归属校验）；否则按 status/limit（默认 5 最大 10）分页。 */
    BookingDetailResult getBookingDetail(Long customerId, Long bookingId, String status, Integer limit);
}
