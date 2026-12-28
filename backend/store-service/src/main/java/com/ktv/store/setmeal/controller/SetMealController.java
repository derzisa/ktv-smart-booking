package com.ktv.store.setmeal.controller;

import com.ktv.common.result.Result;
import com.ktv.store.setmeal.dto.SetMealQueryDTO;
import com.ktv.store.setmeal.dto.SetMealSaveDTO;
import com.ktv.store.setmeal.dto.SetMealUpdateDTO;
import com.ktv.store.setmeal.service.SetMealService;
import com.ktv.store.setmeal.vo.SetMealVO;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 套餐（set_meal）管理端接口。路径沿用 openapi 已冻结的 /api/packages
 * （网关只路由该前缀，避免改网关）。
 */
@RestController
@RequestMapping("/api/packages")
@RequiredArgsConstructor
public class SetMealController {

    private final SetMealService setMealService;

    /** 套餐列表（按契约返回数组，不分页；name/status 筛选；含 roomTypeIds） */
    @GetMapping
    public Result<List<SetMealVO>> listSetMeal(SetMealQueryDTO queryDTO) {
        return Result.ok(setMealService.listSetMeal(queryDTO));
    }

    /** 新增套餐（含套餐-类型关联） */
    @PostMapping
    public Result<?> addSetMeal(@Validated @RequestBody SetMealSaveDTO saveDTO) {
        setMealService.addSetMeal(saveDTO);
        return Result.ok();
    }

    /** 删除套餐（逻辑删 + 物理删映射） */
    @DeleteMapping("/{id}")
    public Result<?> deleteSetMeal(@PathVariable("id") Long id) {
        setMealService.deleteSetMealById(id);
        return Result.ok();
    }

    /** 局部修改套餐（PATCH；roomTypeIds 非空时整体替换关联） */
    @PatchMapping("/{id}")
    public Result<?> updateSetMeal(@PathVariable("id") Long id, @Validated @RequestBody SetMealUpdateDTO updateDTO) {
        setMealService.updateSetMealById(id, updateDTO);
        return Result.ok();
    }

    /** 套餐详情（含 roomTypeIds） */
    @GetMapping("/{id}")
    public Result<SetMealVO> getSetMeal(@PathVariable("id") Long id) {
        return Result.ok(setMealService.getSetMealById(id));
    }
}