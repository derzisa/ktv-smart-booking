package com.ktv.transaction.client;

import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.config.FeignConfig;
import com.ktv.transaction.util.FeignResponses;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/** store-service 包厢读取；路径与 RoomController 完全一致，不重写。 */
@FeignClient(name = "store-service", contextId = "roomReadClient", configuration = FeignConfig.class)
public interface RoomReadClient {

    @GetMapping("/api/rooms")
    Result<PageResult<RoomReadDTO>> page(
            @RequestParam("storeId") Long storeId,
            @RequestParam("page") Integer page,
            @RequestParam("size") Integer size,
            @RequestParam(value = "roomTypeId", required = false) Long roomTypeId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "capacityMin", required = false) Integer capacityMin
    );

    @GetMapping("/api/rooms/{id}")
    Result<RoomReadDTO> getById(@PathVariable("id") Long id);

    default PageResult<RoomReadDTO> requirePage(Long storeId, Integer page, Integer size,
                                                Long roomTypeId, String status, Integer capacityMin) {
        return FeignResponses.requireData(page(storeId, page, size, roomTypeId, status, capacityMin), "包厢列表");
    }

    default RoomReadDTO requireById(Long id) {
        return FeignResponses.requireData(getById(id), "包厢");
    }
}