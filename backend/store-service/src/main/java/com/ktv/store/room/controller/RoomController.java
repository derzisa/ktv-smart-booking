package com.ktv.store.room.controller;

import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.store.room.dto.RoomQueryDTO;
import com.ktv.store.room.dto.RoomSaveDTO;
import com.ktv.store.room.dto.RoomUpdateDTO;
import com.ktv.store.room.service.RoomService;
import com.ktv.store.room.vo.RoomVO;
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

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    /** 分页查询包厢（storeId/roomTypeId/status/capacityMin 可筛选） */
    @GetMapping
    public Result<PageResult<RoomVO>> pageQueryRoom(RoomQueryDTO queryDTO) {
        return Result.ok(roomService.pageQueryRoom(queryDTO));
    }

    /** 新增包厢 */
    @PostMapping
    public Result<?> addRoom(@Validated @RequestBody RoomSaveDTO saveDTO) {
        roomService.addRoom(saveDTO);
        return Result.ok();
    }

    /** 删除包厢（逻辑删） */
    @DeleteMapping("/{id}")
    public Result<?> deleteRoom(@PathVariable("id") Long id) {
        roomService.deleteRoomById(id);
        return Result.ok();
    }

    /** 局部修改包厢（PATCH：只更新传入的字段） */
    @PatchMapping("/{id}")
    public Result<?> updateRoom(@PathVariable("id") Long id, @Validated @RequestBody RoomUpdateDTO updateDTO) {
        roomService.updateRoomById(id, updateDTO);
        return Result.ok();
    }

    /** 包厢详情 */
    @GetMapping("/{id}")
    public Result<RoomVO> getRoom(@PathVariable("id") Long id) {
        return Result.ok(roomService.getRoomById(id));
    }
}