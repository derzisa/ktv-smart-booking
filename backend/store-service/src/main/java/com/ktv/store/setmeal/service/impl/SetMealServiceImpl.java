package com.ktv.store.setmeal.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.store.roomtype.mapper.RoomTypeMapper;
import com.ktv.store.setmeal.dto.SetMealQueryDTO;
import com.ktv.store.setmeal.dto.SetMealSaveDTO;
import com.ktv.store.setmeal.dto.SetMealUpdateDTO;
import com.ktv.store.setmeal.entity.SetMealDO;
import com.ktv.store.setmeal.entity.SetMealRoomTypeDO;
import com.ktv.store.setmeal.mapper.SetMealMapper;
import com.ktv.store.setmeal.service.SetMealRoomTypeService;
import com.ktv.store.setmeal.service.SetMealService;
import com.ktv.store.setmeal.vo.SetMealVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SetMealServiceImpl extends ServiceImpl<SetMealMapper, SetMealDO> implements SetMealService {

    private final RoomTypeMapper roomTypeMapper;
    private final SetMealRoomTypeService setMealRoomTypeService;

    @Override
    public List<SetMealVO> listSetMeal(SetMealQueryDTO queryDTO) {
        LambdaQueryWrapper<SetMealDO> wrapper = new LambdaQueryWrapper<SetMealDO>()
                .like(StringUtils.hasText(queryDTO.getName()), SetMealDO::getName, queryDTO.getName())
                .eq(StringUtils.hasText(queryDTO.getStatus()), SetMealDO::getStatus, queryDTO.getStatus())
                .orderByDesc(SetMealDO::getCreatedAt);

        List<SetMealDO> records = list(wrapper);
        List<Long> mealIds = records.stream().map(SetMealDO::getId).toList();
        Map<Long, List<Long>> typeIdMap = loadRoomTypeIds(mealIds);

        return records.stream()
                .map(meal -> toVO(meal, typeIdMap.getOrDefault(meal.getId(), List.of())))
                .toList();
    }

    @Override
    @Transactional
    public void addSetMeal(SetMealSaveDTO saveDTO) {
        List<Long> roomTypeIds = distinctIds(saveDTO.getRoomTypeIds());
        requireRoomTypesExist(roomTypeIds);

        SetMealDO meal = new SetMealDO();
        BeanUtils.copyProperties(saveDTO, meal);
        meal.setPrice(saveDTO.getPriceAmount());
        if (!save(meal)) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "新增套餐失败");
        }
        saveMappings(meal.getId(), roomTypeIds);
    }

    @Override
    @Transactional
    public void deleteSetMealById(Long id) {
        if (getById(id) == null) {
            throw new BizException(ResultCode.NOT_FOUND, "套餐不存在");
        }
        if (!removeById(id)) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "删除套餐失败");
        }
        removeMappings(id);
    }

    @Override
    @Transactional
    public void updateSetMealById(Long id, SetMealUpdateDTO updateDTO) {
        if (getById(id) == null) {
            throw new BizException(ResultCode.NOT_FOUND, "套餐不存在");
        }
        boolean hasMealFields = updateDTO.getName() != null || updateDTO.getDurationMinutes() != null
                || updateDTO.getPriceAmount() != null || updateDTO.getStatus() != null;
        boolean replaceMapping = updateDTO.getRoomTypeIds() != null;
        if (!hasMealFields && !replaceMapping) {
            throw new BizException(ResultCode.PARAM_ERROR, "没有可更新的字段");
        }

        if (hasMealFields) {
            SetMealDO meal = new SetMealDO();
            BeanUtils.copyProperties(updateDTO, meal);   // name/durationMinutes/status
            meal.setPrice(updateDTO.getPriceAmount());    // priceAmount ↔ price 跨名
            meal.setId(id);
            if (!updateById(meal)) {
                throw new BizException(ResultCode.SYSTEM_ERROR, "修改套餐失败");
            }
        }
        if (replaceMapping) {
            List<Long> roomTypeIds = distinctIds(updateDTO.getRoomTypeIds());
            if (roomTypeIds.isEmpty()) {
                throw new BizException(ResultCode.PARAM_ERROR, "套餐至少要关联一个包厢类型");
            }
            requireRoomTypesExist(roomTypeIds);
            removeMappings(id);
            saveMappings(id, roomTypeIds);
        }
    }

    @Override
    public SetMealVO getSetMealById(Long id) {
        SetMealDO meal = getById(id);
        if (meal == null) {
            throw new BizException(ResultCode.NOT_FOUND, "套餐不存在");
        }
        Map<Long, List<Long>> typeIdMap = loadRoomTypeIds(List.of(id));
        return toVO(meal, typeIdMap.getOrDefault(id, List.of()));
    }

    private SetMealVO toVO(SetMealDO meal, List<Long> roomTypeIds) {
        SetMealVO vo = new SetMealVO();
        BeanUtils.copyProperties(meal, vo);       // id/name/durationMinutes/status
        vo.setPriceAmount(meal.getPrice());       // price ↔ priceAmount 跨名
        vo.setStoreId(null);                      // 套餐全局，按契约返回 null
        vo.setRoomTypeIds(roomTypeIds);
        return vo;
    }

    private Map<Long, List<Long>> loadRoomTypeIds(List<Long> setMealIds) {
        if (setMealIds.isEmpty()) {
            return Map.of();
        }
        return setMealRoomTypeService.list(new LambdaQueryWrapper<SetMealRoomTypeDO>()
                        .in(SetMealRoomTypeDO::getSetMealId, setMealIds))
                .stream()
                .collect(Collectors.groupingBy(SetMealRoomTypeDO::getSetMealId,
                        Collectors.mapping(SetMealRoomTypeDO::getRoomTypeId, Collectors.toList())));
    }

    private void saveMappings(Long setMealId, List<Long> roomTypeIds) {
        List<SetMealRoomTypeDO> mappings = roomTypeIds.stream().map(roomTypeId -> {
            SetMealRoomTypeDO mapping = new SetMealRoomTypeDO();
            mapping.setSetMealId(setMealId);
            mapping.setRoomTypeId(roomTypeId);
            return mapping;
        }).toList();
        setMealRoomTypeService.saveBatch(mappings);
    }

    private void removeMappings(Long setMealId) {
        setMealRoomTypeService.remove(new LambdaQueryWrapper<SetMealRoomTypeDO>()
                .eq(SetMealRoomTypeDO::getSetMealId, setMealId));
    }

    private List<Long> distinctIds(List<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        Set<Long> distinct = ids.stream().filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return List.copyOf(distinct);
    }

    private void requireRoomTypesExist(List<Long> roomTypeIds) {
        if (roomTypeIds.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "套餐至少要关联一个包厢类型");
        }
        int found = roomTypeMapper.selectBatchIds(roomTypeIds).size();
        if (found != roomTypeIds.size()) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢类型不存在");
        }
    }
}