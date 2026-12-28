package com.ktv.store.roomtype.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.ktv.store.roomtype.dto.RoomTypeQueryDTO;
import com.ktv.store.roomtype.dto.RoomTypeSaveDTO;
import com.ktv.store.roomtype.dto.RoomTypeUpdateDTO;
import com.ktv.store.roomtype.entity.RoomTypeDO;
import com.ktv.store.roomtype.vo.RoomTypeVO;

import java.util.List;

public interface RoomTypeService extends IService<RoomTypeDO> {

    List<RoomTypeVO> listRoomType(RoomTypeQueryDTO queryDTO);

    void addRoomType(RoomTypeSaveDTO saveDTO);

    void deleteRoomTypeById(Long id);

    void updateRoomTypeById(Long id, RoomTypeUpdateDTO updateDTO);

    RoomTypeVO getRoomTypeById(Long id);
}