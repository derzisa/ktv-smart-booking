package com.ktv.ai.client;

import com.ktv.ai.config.FeignConfig;
import com.ktv.ai.model.dto.client.SetMealReadDTO;
import com.ktv.ai.util.FeignResponses;
import com.ktv.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** store-service 套餐读取；路径与 SetMealController 完全一致，不重写。 */
@FeignClient(name = "store-service", contextId = "setMealReadClient", configuration = FeignConfig.class)
public interface SetMealReadClient {

    /** 实际 Controller 接收 name/status 筛选并返回数组（不分页）。 */
    @GetMapping("/api/packages")
    Result<List<SetMealReadDTO>> list(
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "status", required = false) String status
    );

    @GetMapping("/api/packages/{id}")
    Result<SetMealReadDTO> getById(@PathVariable("id") Long id);

    default List<SetMealReadDTO> requireList(String name, String status) {
        return FeignResponses.requireData(list(name, status), "套餐列表");
    }

    default SetMealReadDTO requireById(Long id) {
        return FeignResponses.requireData(getById(id), "套餐");
    }
}