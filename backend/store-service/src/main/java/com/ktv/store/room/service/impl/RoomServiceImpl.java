package com.ktv.store.room.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.store.room.dto.RoomQueryDTO;
import com.ktv.store.room.dto.RoomSaveDTO;
import com.ktv.store.room.dto.RoomUpdateDTO;
import com.ktv.store.room.entity.RoomDO;
import com.ktv.store.room.mapper.RoomMapper;
import com.ktv.store.room.service.RoomService;
import com.ktv.store.room.vo.BrowseRoomVO;
import com.ktv.store.room.vo.RoomVO;
import com.ktv.store.roomtype.entity.RoomTypeDO;
import com.ktv.store.roomtype.mapper.RoomTypeMapper;
import com.ktv.store.setmeal.entity.SetMealDO;
import com.ktv.store.setmeal.entity.SetMealRoomTypeDO;
import com.ktv.store.setmeal.mapper.SetMealMapper;
import com.ktv.store.setmeal.mapper.SetMealRoomTypeMapper;
import com.ktv.store.setmeal.vo.SetMealVO;
import com.ktv.store.store.mapper.StoreMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RoomServiceImpl extends ServiceImpl<RoomMapper, RoomDO> implements RoomService {

    private static final String ROOM_STATUS_ENABLED = "ENABLED";
    private static final String SET_MEAL_ON_SALE = "ON_SALE";

    private final RoomTypeMapper roomTypeMapper;
    private final StoreMapper storeMapper;
    private final SetMealMapper setMealMapper;
    private final SetMealRoomTypeMapper setMealRoomTypeMapper;

    @Override
    public PageResult<RoomVO> pageQueryRoom(RoomQueryDTO queryDTO) {
        Page<RoomDO> page = new Page<>(queryDTO.getPage(), queryDTO.getSize());
        LambdaQueryWrapper<RoomDO> wrapper = new LambdaQueryWrapper<RoomDO>()
                .eq(queryDTO.getStoreId() != null, RoomDO::getStoreId, queryDTO.getStoreId())
                .eq(queryDTO.getRoomTypeId() != null, RoomDO::getRoomTypeId, queryDTO.getRoomTypeId())
                .eq(StringUtils.hasText(queryDTO.getStatus()), RoomDO::getStatus, queryDTO.getStatus())
                .orderByDesc(RoomDO::getCreatedAt);

        // capacityMin 按包厢类型的 max_capacity 过滤：先取满足条件的类型 id，再 in 过滤包厢
        if (queryDTO.getCapacityMin() != null) {
            List<Long> matchedTypeIds = roomTypeMapper.selectList(
                            new LambdaQueryWrapper<RoomTypeDO>().ge(RoomTypeDO::getMaxCapacity, queryDTO.getCapacityMin()))
                    .stream().map(RoomTypeDO::getId).toList();
            if (matchedTypeIds.isEmpty()) {
                return new PageResult<>(List.of(), 0, queryDTO.getPage(), queryDTO.getSize());
            }
            wrapper.in(RoomDO::getRoomTypeId, matchedTypeIds);
        }

        Page<RoomDO> result = page(page, wrapper);
        List<RoomDO> records = result.getRecords();

        Set<Long> typeIds = records.stream().map(RoomDO::getRoomTypeId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, RoomTypeDO> typeMap = typeIds.isEmpty() ? Map.of()
                : roomTypeMapper.selectBatchIds(typeIds).stream()
                .collect(Collectors.toMap(RoomTypeDO::getId, Function.identity()));

        List<RoomVO> vos = records.stream()
                .map(room -> toVO(room, typeMap.get(room.getRoomTypeId())))
                .toList();
        return new PageResult<>(vos, result.getTotal(), queryDTO.getPage(), queryDTO.getSize());
    }

    @Override
    public PageResult<BrowseRoomVO> browseStoreRooms(RoomQueryDTO queryDTO) {
        Page<RoomDO> page = new Page<>(queryDTO.getPage(), queryDTO.getSize());
        LambdaQueryWrapper<RoomDO> wrapper = new LambdaQueryWrapper<RoomDO>()
                .eq(RoomDO::getStoreId, queryDTO.getStoreId())
                .eq(queryDTO.getRoomTypeId() != null, RoomDO::getRoomTypeId, queryDTO.getRoomTypeId())
                .eq(RoomDO::getStatus, ROOM_STATUS_ENABLED)
                .orderByDesc(RoomDO::getCreatedAt);

        // capacityMin 按包厢类型的 max_capacity 过滤：先取满足条件的类型 id，再 in 过滤包厢
        if (queryDTO.getCapacityMin() != null) {
            List<Long> matchedTypeIds = roomTypeMapper.selectList(
                            new LambdaQueryWrapper<RoomTypeDO>().ge(RoomTypeDO::getMaxCapacity, queryDTO.getCapacityMin()))
                    .stream().map(RoomTypeDO::getId).toList();
            if (matchedTypeIds.isEmpty()) {
                return new PageResult<>(List.of(), 0, queryDTO.getPage(), queryDTO.getSize());
            }
            wrapper.in(RoomDO::getRoomTypeId, matchedTypeIds);
        }

        Page<RoomDO> result = page(page, wrapper);
        List<RoomDO> records = result.getRecords();

        Set<Long> typeIds = records.stream().map(RoomDO::getRoomTypeId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, RoomTypeDO> typeMap = typeIds.isEmpty() ? Map.of()
                : roomTypeMapper.selectBatchIds(typeIds).stream()
                .collect(Collectors.toMap(RoomTypeDO::getId, Function.identity()));
        Map<Long, List<SetMealVO>> mealsByTypeId = loadOnSaleMealsByRoomType(typeIds);

        List<BrowseRoomVO> vos = records.stream()
                .map(room -> toBrowseVO(room, typeMap.get(room.getRoomTypeId()),
                        mealsByTypeId.getOrDefault(room.getRoomTypeId(), List.of())))
                .toList();
        return new PageResult<>(vos, result.getTotal(), queryDTO.getPage(), queryDTO.getSize());
    }

    @Override
    public BrowseRoomVO browseRoomDetail(Long id) {
        RoomDO room = getById(id);
        if (room == null || !ROOM_STATUS_ENABLED.equals(room.getStatus())) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢不存在");
        }
        Set<Long> typeIds = room.getRoomTypeId() == null ? Set.of() : Set.of(room.getRoomTypeId());
        Map<Long, List<SetMealVO>> mealsByTypeId = loadOnSaleMealsByRoomType(typeIds);
        return toBrowseVO(room, roomTypeMapper.selectById(room.getRoomTypeId()),
                mealsByTypeId.getOrDefault(room.getRoomTypeId(), List.of()));
    }

    /**
     * 批量取「房型 → 适用在售套餐」：先按房型查关联表拿候选套餐，再一次查在售套餐，内存按房型分组。
     * <p>避免 N+1；套餐的 roomTypeIds 用第二次关联查询补齐，保证与 packages 接口返回一致。
     */
    private Map<Long, List<SetMealVO>> loadOnSaleMealsByRoomType(Set<Long> roomTypeIds) {
        if (roomTypeIds.isEmpty()) {
            return Map.of();
        }
        List<SetMealRoomTypeDO> typeMappings = setMealRoomTypeMapper.selectList(
                new LambdaQueryWrapper<SetMealRoomTypeDO>().in(SetMealRoomTypeDO::getRoomTypeId, roomTypeIds));
        Set<Long> candidateMealIds = typeMappings.stream().map(SetMealRoomTypeDO::getSetMealId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (candidateMealIds.isEmpty()) {
            return Map.of();
        }

        List<SetMealDO> onSaleMeals = setMealMapper.selectList(new LambdaQueryWrapper<SetMealDO>()
                .in(SetMealDO::getId, candidateMealIds)
                .eq(SetMealDO::getStatus, SET_MEAL_ON_SALE)
                .orderByDesc(SetMealDO::getCreatedAt));
        if (onSaleMeals.isEmpty()) {
            return Map.of();
        }

        Set<Long> onSaleMealIds = onSaleMeals.stream().map(SetMealDO::getId).collect(Collectors.toSet());
        Map<Long, List<Long>> roomTypeIdsByMeal = setMealRoomTypeMapper.selectList(
                        new LambdaQueryWrapper<SetMealRoomTypeDO>()
                                .in(SetMealRoomTypeDO::getSetMealId, onSaleMealIds))
                .stream()
                .collect(Collectors.groupingBy(SetMealRoomTypeDO::getSetMealId,
                        Collectors.mapping(SetMealRoomTypeDO::getRoomTypeId, Collectors.toList())));

        Map<Long, List<SetMealVO>> mealsByRoomType = new HashMap<>();
        for (SetMealDO meal : onSaleMeals) {
            List<Long> mealRoomTypeIds = roomTypeIdsByMeal.getOrDefault(meal.getId(), List.of());
            SetMealVO mealVO = toSetMealVO(meal, mealRoomTypeIds);
            for (Long roomTypeId : mealRoomTypeIds) {
                if (roomTypeIds.contains(roomTypeId)) {
                    mealsByRoomType.computeIfAbsent(roomTypeId, key -> new ArrayList<>()).add(mealVO);
                }
            }
        }
        return mealsByRoomType;
    }

    private BrowseRoomVO toBrowseVO(RoomDO room, RoomTypeDO roomType, List<SetMealVO> setMeals) {
        BrowseRoomVO vo = new BrowseRoomVO();
        BeanUtils.copyProperties(room, vo);
        if (roomType != null) {
            vo.setRoomTypeName(roomType.getName());
            vo.setMinCapacity(roomType.getMinCapacity());
            vo.setMaxCapacity(roomType.getMaxCapacity());
            vo.setCapacity(roomType.getMaxCapacity());
        }
        vo.setSetMeals(setMeals);
        return vo;
    }

    private SetMealVO toSetMealVO(SetMealDO meal, List<Long> roomTypeIds) {
        SetMealVO vo = new SetMealVO();
        BeanUtils.copyProperties(meal, vo);       // id/name/durationMinutes/status
        vo.setPriceAmount(meal.getPrice());       // price ↔ priceAmount 跨名
        vo.setStoreId(null);                      // 套餐全局，按契约返回 null
        vo.setRoomTypeIds(roomTypeIds);
        return vo;
    }

    @Override
    public void addRoom(RoomSaveDTO saveDTO) {
        requireStoreExists(saveDTO.getStoreId());
        requireRoomTypeExists(saveDTO.getRoomTypeId());

        RoomDO room = new RoomDO();
        BeanUtils.copyProperties(saveDTO, room);
        if (!save(room)) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "新增包厢失败");
        }
    }

    @Override
    public void deleteRoomById(Long id) {
        if (!removeById(id)) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢不存在");
        }
    }

    @Override
    public void updateRoomById(Long id, RoomUpdateDTO updateDTO) {
        requireRoomExists(id);
        if (updateDTO.getStoreId() != null) {
            requireStoreExists(updateDTO.getStoreId());
        }
        if (updateDTO.getRoomTypeId() != null) {
            requireRoomTypeExists(updateDTO.getRoomTypeId());
        }
        if (!hasChanges(updateDTO)) {
            throw new BizException(ResultCode.PARAM_ERROR, "没有可更新的字段");
        }

        RoomDO room = new RoomDO();
        BeanUtils.copyProperties(updateDTO, room);
        room.setId(id);
        if (!updateById(room)) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "修改包厢失败");
        }
    }

    @Override
    public RoomVO getRoomById(Long id) {
        RoomDO room = getById(id);
        if (room == null) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢不存在");
        }
        return toVO(room, roomTypeMapper.selectById(room.getRoomTypeId()));
    }

    private RoomVO toVO(RoomDO room, RoomTypeDO roomType) {
        RoomVO vo = new RoomVO();
        BeanUtils.copyProperties(room, vo);
        if (roomType != null) {
            vo.setRoomTypeName(roomType.getName());
            vo.setMinCapacity(roomType.getMinCapacity());
            vo.setMaxCapacity(roomType.getMaxCapacity());
            vo.setCapacity(roomType.getMaxCapacity());
        }
        return vo;
    }

    private void requireRoomExists(Long id) {
        if (getById(id) == null) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢不存在");
        }
    }

    private void requireStoreExists(Long storeId) {
        if (storeMapper.selectById(storeId) == null) {
            throw new BizException(ResultCode.NOT_FOUND, "门店不存在");
        }
    }

    private void requireRoomTypeExists(Long roomTypeId) {
        if (roomTypeMapper.selectById(roomTypeId) == null) {
            throw new BizException(ResultCode.NOT_FOUND, "包厢类型不存在");
        }
    }

    private boolean hasChanges(RoomUpdateDTO dto) {
        return dto.getStoreId() != null || dto.getName() != null || dto.getRoomTypeId() != null
                || dto.getStatus() != null || dto.getRemark() != null;
    }
}