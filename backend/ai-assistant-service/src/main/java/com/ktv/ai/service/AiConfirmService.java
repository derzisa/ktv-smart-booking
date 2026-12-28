package com.ktv.ai.service;

import com.ktv.ai.model.dto.chat.AiConfirmRequest;
import com.ktv.common.result.Result;
import org.springframework.http.ResponseEntity;

/**
 * AI 两阶段确认执行服务：一次性消费 confirmToken，经 transaction-service 内部接口执行下单/取消。
 * 不调模型、不加 @Transactional、不在内轮询 creation-status。
 */
public interface AiConfirmService {

    /**
     * 执行确认：BOOK → 200 BookingCreatedVO / 202 BookingCreationAcceptedVO；CANCEL → 200 data=null。
     * 现有业务异常（40901/40902/40401/40302 等）原样抛出。
     */
    ResponseEntity<Result<?>> confirm(Long customerId, AiConfirmRequest request);
}
