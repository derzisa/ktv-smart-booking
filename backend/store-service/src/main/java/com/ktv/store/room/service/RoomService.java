package com.ktv.store.room.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.ktv.common.result.PageResult;
import com.ktv.store.room.dto.RoomQueryDTO;
import com.ktv.store.room.dto.RoomSaveDTO;
import com.ktv.store.room.dto.RoomUpdateDTO;
import com.ktv.store.room.entity.RoomDO;
import com.ktv.store.room.vo.BrowseRoomVO;
import com.ktv.store.room.vo.RoomVO;

public interface RoomService extends IService<RoomDO> {

    PageResult<RoomVO> pageQueryRoom(RoomQueryDTO queryDTO);

    PageResult<BrowseRoomVO> browseStoreRooms(RoomQueryDTO queryDTO);

    BrowseRoomVO browseRoomDetail(Long id);

    void addRoom(RoomSaveDTO saveDTO);

    void deleteRoomById(Long id);

    void updateRoomById(Long id, RoomUpdateDTO updateDTO);

    RoomVO getRoomById(Long id);
}