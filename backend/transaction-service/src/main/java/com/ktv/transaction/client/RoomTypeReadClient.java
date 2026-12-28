package com.ktv.transaction.client;

import com.ktv.common.result.Result;
import com.ktv.transaction.client.dto.RoomTypeReadDTO;
import com.ktv.transaction.config.FeignConfig;
import com.ktv.transaction.util.FeignResponses;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** store-service 包厢类型读取；路径与 RoomTypeController 完全一致，不重写。 */
@FeignClient(name = "store-service", contextId = "roomTypeReadClient", configuration = FeignConfig.class)
public interface RoomTypeReadClient {

    @GetMapping("/api/room-types/{id}")
    Result<RoomTypeReadDTO> getById(@PathVariable("id") Long id);

    default RoomTypeReadDTO requireById(Long id) {
        return FeignResponses.requireData(getById(id), "包厢类型");
    }
}
