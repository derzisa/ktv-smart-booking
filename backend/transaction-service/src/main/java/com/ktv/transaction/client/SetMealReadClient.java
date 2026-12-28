package com.ktv.transaction.client;

import com.ktv.common.result.Result;
import com.ktv.transaction.client.dto.SetMealReadDTO;
import com.ktv.transaction.config.FeignConfig;
import com.ktv.transaction.util.FeignResponses;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** store-service 套餐读取；路径与 SetMealController 完全一致，不重写。 */
@FeignClient(name = "store-service", contextId = "setMealReadClient", configuration = FeignConfig.class)
public interface SetMealReadClient {

    @GetMapping("/api/packages/{id}")
    Result<SetMealReadDTO> getById(@PathVariable("id") Long id);

    default SetMealReadDTO requireById(Long id) {
        return FeignResponses.requireData(getById(id), "套餐");
    }
}
