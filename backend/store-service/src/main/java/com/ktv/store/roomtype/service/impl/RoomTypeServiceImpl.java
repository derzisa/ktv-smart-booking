package com.ktv.store.roomtype.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.store.room.entity.RoomDO;
import com.ktv.store.room.mapper.RoomMapper;
import com.ktv.store.roomtype.dto.RoomTypeQueryDTO;
import com.ktv.store.roomtype.dto.RoomTypeSaveDTO;
import com.ktv.store.roomtype.dto.RoomTypeUpdateDTO;
import com.ktv.store.roomtype.entity.RoomTypeDO;
import com.ktv.store.roomtype.mapper.RoomTypeMapper;
import com.ktv.store.roomtype.service.RoomTypeService;
import com.ktv.store.roomtype.vo.RoomTypeVO;
import com.ktv.store.setmeal.entity.SetMealRoomTypeDO;
import com.ktv.store.setmeal.mapper.SetMealRoomTypeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RoomTypeServiceImpl extends ServiceImpl<RoomTypeMapper, RoomTypeDO> implements RoomTypeService {

    private final RoomMapper roomMapper;
    private final SetMealRoomTypeMapper setMealRoomTypeMapper;

    @Override
    public List<RoomTypeVO> listRoomType(RoomTypeQueryDTO queryDTO) {
        LambdaQueryWrapper<RoomTypeDO> wrapper = new LambdaQueryWrapper<RoomTypeDO>()
                .like(StringUtils.hasText(queryDTO.getName()), RoomTypeDO::getName, queryDTO.getName())
                .orderByDesc(RoomTypeDO::getCreatedAt);
        return list(wrapper).stream().map(this::toVO).toList();
    }

    @Override
    public void addRoomType(RoomTypeSaveDTO saveDTO) {
        checkCapacityRange(saveDTO.getMinCapacity(), saveDTO.getMaxCapacity());

        RoomTypeDO roomType = new RoomTypeDO();
        BeanUtils.copyProperties(saveDTO, roomType);
        if (!save(roomType)) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "新增包厢类型失败");
        }
    }

    @Override
    public void deleteRoomTypeById(Long id) {
        RoomTypeDO roomType = getById(id);
        if (roomType == null) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢类型不存在");
        }
        Long roomCount = roomMapper.selectCount(
                new LambdaQueryWrapper<RoomDO>().eq(RoomDO::getRoomTypeId, id));
        if (roomCount != null && roomCount > 0) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED, "该包厢类型已被包厢使用，不能删除");
        }
        Long mealCount = setMealRoomTypeMapper.selectCount(
                new LambdaQueryWrapper<SetMealRoomTypeDO>().eq(SetMealRoomTypeDO::getRoomTypeId, id));
        if (mealCount != null && mealCount > 0) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED, "该包厢类型已被套餐关联，不能删除");
        }
        if (!removeById(id)) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "删除包厢类型失败");
        }
    }

    @Override
    public void updateRoomTypeById(Long id, RoomTypeUpdateDTO updateDTO) {
        RoomTypeDO existing = getById(id);
        if (existing == null) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢类型不存在");
        }
        if (!hasChanges(updateDTO)) {
            throw new BizException(ResultCode.PARAM_ERROR, "没有可更新的字段");
        }
        // 局部更新时按"合并后的值"校验人数区间
        int min = updateDTO.getMinCapacity() != null ? updateDTO.getMinCapacity() : existing.getMinCapacity();
        int max = updateDTO.getMaxCapacity() != null ? updateDTO.getMaxCapacity() : existing.getMaxCapacity();
        checkCapacityRange(min, max);

        RoomTypeDO roomType = new RoomTypeDO();
        BeanUtils.copyProperties(updateDTO, roomType);
        roomType.setId(id);
        if (!updateById(roomType)) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "修改包厢类型失败");
        }
    }

    @Override
    public RoomTypeVO getRoomTypeById(Long id) {
        RoomTypeDO roomType = getById(id);
        if (roomType == null) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢类型不存在");
        }
        return toVO(roomType);
    }

    private RoomTypeVO toVO(RoomTypeDO roomType) {
        RoomTypeVO vo = new RoomTypeVO();
        BeanUtils.copyProperties(roomType, vo);
        vo.setStoreId(null); // 包厢类型全局，按契约返回 null
        return vo;
    }

    private void checkCapacityRange(Integer minCapacity, Integer maxCapacity) {
        if (minCapacity == null || maxCapacity == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "最小/最大人数不能为空");
        }
        if (minCapacity > maxCapacity) {
            throw new BizException(ResultCode.PARAM_ERROR, "最小人数不能大于最大人数");
        }
    }

    private boolean hasChanges(RoomTypeUpdateDTO dto) {
        return dto.getName() != null || dto.getMinCapacity() != null
                || dto.getMaxCapacity() != null || dto.getRemark() != null;
    }
}