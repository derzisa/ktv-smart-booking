package com.ktv.store.room.controller;

import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.store.room.dto.RoomQueryDTO;
import com.ktv.store.room.service.RoomService;
import com.ktv.store.room.vo.BrowseRoomVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户端包厢浏览（匿名）：一次返回房间 + 房型 + 该房型适用在售套餐。
 * <p>管理端 CRUD 仍在 RoomController，路径与出参互不影响。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RoomBrowseController {

    private final RoomService roomService;

    /** 用户端包厢浏览列表：仅 ENABLED，可按房型 / 人数下限筛选 */
    @GetMapping("/stores/{storeId}/rooms/browse")
    public Result<PageResult<BrowseRoomVO>> browseStoreRooms(@PathVariable("storeId") Long storeId,
                                                             RoomQueryDTO queryDTO) {
        queryDTO.setStoreId(storeId);
        return Result.ok(roomService.browseStoreRooms(queryDTO));
    }

    /** 用户端包厢浏览详情：不存在或非 ENABLED 统一返回 40401 */
    @GetMapping("/rooms/{id}/browse")
    public Result<BrowseRoomVO> browseRoomDetail(@PathVariable("id") Long id) {
        return Result.ok(roomService.browseRoomDetail(id));
    }
}
