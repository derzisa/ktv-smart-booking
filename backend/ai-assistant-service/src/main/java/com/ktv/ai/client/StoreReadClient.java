package com.ktv.ai.client;

import com.ktv.ai.config.FeignConfig;
import com.ktv.ai.model.dto.client.StoreReadDTO;
import com.ktv.ai.util.FeignResponses;
import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/** store-service 门店读取；路径与 StoreController 完全一致，不重写。 */
@FeignClient(name = "store-service", contextId = "storeReadClient", configuration = FeignConfig.class)
public interface StoreReadClient {

    @GetMapping("/api/stores")
    Result<PageResult<StoreReadDTO>> page(
            @RequestParam("page") Integer page,
            @RequestParam("size") Integer size,
            @RequestParam(value = "city", required = false) String city,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "keyword", required = false) String keyword
    );

    @GetMapping("/api/stores/{id}")
    Result<StoreReadDTO> getById(@PathVariable("id") Long id);

    default PageResult<StoreReadDTO> requirePage(Integer page, Integer size, String city, String status, String keyword) {
        return FeignResponses.requireData(page(page, size, city, status, keyword), "门店列表");
    }

    default StoreReadDTO requireById(Long id) {
        return FeignResponses.requireData(getById(id), "门店");
    }
}