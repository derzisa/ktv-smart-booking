package com.ktv.transaction.client;

import com.ktv.common.result.Result;
import com.ktv.transaction.client.dto.StoreReadDTO;
import com.ktv.transaction.config.FeignConfig;
import com.ktv.transaction.util.FeignResponses;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** store-service 门店读取；路径与 StoreController 完全一致，不重写。 */
@FeignClient(name = "store-service", contextId = "storeReadClient", configuration = FeignConfig.class)
public interface StoreReadClient {

    @GetMapping("/api/stores/{id}")
    Result<StoreReadDTO> getById(@PathVariable("id") Long id);

    default StoreReadDTO requireById(Long id) {
        return FeignResponses.requireData(getById(id), "门店");
    }
}
