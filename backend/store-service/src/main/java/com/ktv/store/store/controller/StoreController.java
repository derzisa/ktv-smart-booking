package com.ktv.store.store.controller;

import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.store.store.dto.StoreQueryDTO;
import com.ktv.store.store.dto.StoreSaveDTO;
import com.ktv.store.store.dto.StoreUpdateDTO;
import com.ktv.store.store.service.StoreService;
import com.ktv.store.store.vo.StoreRegionVO;
import com.ktv.store.store.vo.StoreVO;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/stores")
@RequiredArgsConstructor
public class StoreController {

    private final StoreService storeService;

    /**
     * 分页查询门店数据
     */
    @GetMapping
    public Result<PageResult<StoreVO>> pageQueryStore(StoreQueryDTO queryDTO) {
        return Result.ok(storeService.pageQueryStore(queryDTO));
    }

    /**
     * 查询门店省市区去重列表（H5 城市/区县筛选）
     */
    @GetMapping("/regions")
    public Result<List<StoreRegionVO>> listStoreRegions(
            @RequestParam(value = "status", required = false) String status) {
        return Result.ok(storeService.listStoreRegions(status));
    }

    /**
     * 新增门店
     */
    @PostMapping
    public Result<?> addStore(@Validated @RequestBody StoreSaveDTO saveDTO) {
        storeService.addStore(saveDTO);
        return Result.ok();
    }

    /**
     * 根据id删除门店
     *
     * @param id 门店ID
     */
    @DeleteMapping("/{id}")
    public Result<?> deleteStore(@PathVariable("id") Long id) {
        storeService.deleteStoreById(id);
        return Result.ok();
    }

    /**
     * 根据id局部修改门店（PATCH：只更新传入的字段）
     */
    @PatchMapping("/{id}")
    public Result<?> updateStore(@PathVariable("id") Long id, @Validated @RequestBody StoreUpdateDTO saveDTO) {
        storeService.updateStoreById(id, saveDTO);
        return Result.ok();
    }

    /**
     * 根据id获取门店
     */
    @GetMapping("/{id}")
    public Result<StoreVO> getStore(@PathVariable("id") Long id) {
        return Result.ok(storeService.getStoreById(id));
    }
}
