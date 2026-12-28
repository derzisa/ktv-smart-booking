package com.ktv.store.roomtype.controller;

import com.ktv.common.result.Result;
import com.ktv.store.roomtype.dto.RoomTypeQueryDTO;
import com.ktv.store.roomtype.dto.RoomTypeSaveDTO;
import com.ktv.store.roomtype.dto.RoomTypeUpdateDTO;
import com.ktv.store.roomtype.service.RoomTypeService;
import com.ktv.store.roomtype.vo.RoomTypeVO;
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

@RestController
@RequestMapping("/api/room-types")
@RequiredArgsConstructor
public class RoomTypeController {

    private final RoomTypeService roomTypeService;

    /** 包厢类型列表（按契约返回数组，不分页；name 模糊筛选） */
    @GetMapping
    public Result<List<RoomTypeVO>> listRoomType(RoomTypeQueryDTO queryDTO) {
        return Result.ok(roomTypeService.listRoomType(queryDTO));
    }

    /** 新增包厢类型 */
    @PostMapping
    public Result<?> addRoomType(@Validated @RequestBody RoomTypeSaveDTO saveDTO) {
        roomTypeService.addRoomType(saveDTO);
        return Result.ok();
    }

    /** 删除包厢类型（逻辑删；被包厢/套餐引用时拒绝） */
    @DeleteMapping("/{id}")
    public Result<?> deleteRoomType(@PathVariable("id") Long id) {
        roomTypeService.deleteRoomTypeById(id);
        return Result.ok();
    }

    /** 局部修改包厢类型（PATCH） */
    @PatchMapping("/{id}")
    public Result<?> updateRoomType(@PathVariable("id") Long id, @Validated @RequestBody RoomTypeUpdateDTO updateDTO) {
        roomTypeService.updateRoomTypeById(id, updateDTO);
        return Result.ok();
    }

    /** 包厢类型详情 */
    @GetMapping("/{id}")
    public Result<RoomTypeVO> getRoomType(@PathVariable("id") Long id) {
        return Result.ok(roomTypeService.getRoomTypeById(id));
    }
}