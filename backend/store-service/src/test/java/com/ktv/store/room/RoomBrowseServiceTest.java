package com.ktv.store.room;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.store.room.dto.RoomQueryDTO;
import com.ktv.store.room.entity.RoomDO;
import com.ktv.store.room.mapper.RoomMapper;
import com.ktv.store.room.service.RoomService;
import com.ktv.store.room.vo.BrowseRoomVO;
import com.ktv.store.roomtype.entity.RoomTypeDO;
import com.ktv.store.roomtype.mapper.RoomTypeMapper;
import com.ktv.store.setmeal.entity.SetMealDO;
import com.ktv.store.setmeal.entity.SetMealRoomTypeDO;
import com.ktv.store.setmeal.mapper.SetMealMapper;
import com.ktv.store.setmeal.mapper.SetMealRoomTypeMapper;
import com.ktv.store.setmeal.vo.SetMealVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用户端包厢浏览（真实 MySQL，不替代为 H2）：
 * 只出 ENABLED 包厢；setMeals 只含「关联该房型且在售」的套餐。
 * 测试数据统一 M7BE01 前缀，前后各物理清理一次，不污染演示数据。
 */
@SpringBootTest
class RoomBrowseServiceTest {

    private static final String MARK = "M7BE01";
    private static final long STORE_ID = 9101L;

    @Autowired
    private RoomService roomService;

    @Autowired
    private RoomMapper roomMapper;

    @Autowired
    private RoomTypeMapper roomTypeMapper;

    @Autowired
    private SetMealMapper setMealMapper;

    @Autowired
    private SetMealRoomTypeMapper setMealRoomTypeMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long smallTypeId;
    private Long largeTypeId;
    private Long enabledSmallRoomId;
    private Long disabledSmallRoomId;
    private Long enabledLargeRoomId;

    @BeforeEach
    void setUp() {
        cleanUp();
        smallTypeId = insertRoomType("M7BE01-小包", 2, 6);
        largeTypeId = insertRoomType("M7BE01-大包", 8, 20);
        enabledSmallRoomId = insertRoom("M7BE01-R1", smallTypeId, "ENABLED");
        disabledSmallRoomId = insertRoom("M7BE01-R2", smallTypeId, "DISABLED");
        insertRoom("M7BE01-R3", smallTypeId, "MAINTENANCE");
        enabledLargeRoomId = insertRoom("M7BE01-R4", largeTypeId, "ENABLED");
        insertMeal("M7BE01-套餐A", "ON_SALE", smallTypeId);
        insertMeal("M7BE01-套餐B", "ON_SALE", smallTypeId, largeTypeId);
        insertMeal("M7BE01-套餐C", "OFF_SALE", smallTypeId);
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    void browseListReturnsOnlyEnabledRoomsWithOnSaleMeals() {
        PageResult<BrowseRoomVO> result = roomService.browseStoreRooms(dto(null, null));

        assertEquals(2, result.getTotal(), "停用/维修中的包厢不得出现");
        Set<String> names = result.getRecords().stream()
                .map(BrowseRoomVO::getName).collect(Collectors.toSet());
        assertEquals(Set.of("M7BE01-R1", "M7BE01-R4"), names);

        BrowseRoomVO small = find(result, "M7BE01-R1");
        assertEquals(Set.of("M7BE01-套餐A", "M7BE01-套餐B"), mealNames(small),
                "小包只含关联该房型且在售的套餐，OFF_SALE 的套餐C 不出现");
        assertEquals(6, small.getCapacity().intValue());
        assertEquals("M7BE01-小包", small.getRoomTypeName());

        BrowseRoomVO large = find(result, "M7BE01-R4");
        assertEquals(Set.of("M7BE01-套餐B"), mealNames(large), "套餐A 未关联大包，不得出现");
        assertTrue(large.getSetMeals().stream().allMatch(meal -> "ON_SALE".equals(meal.getStatus())));

        SetMealVO mealB = large.getSetMeals().get(0);
        assertEquals(Set.of(smallTypeId, largeTypeId), Set.copyOf(mealB.getRoomTypeIds()),
                "套餐 roomTypeIds 必须完整，与 packages 接口一致");
    }

    @Test
    void browseListFiltersByRoomTypeAndCapacity() {
        PageResult<BrowseRoomVO> byType = roomService.browseStoreRooms(dto(largeTypeId, null));
        assertEquals(1, byType.getTotal());
        assertEquals("M7BE01-R4", byType.getRecords().get(0).getName());

        PageResult<BrowseRoomVO> byCapacity = roomService.browseStoreRooms(dto(null, 10));
        assertEquals(1, byCapacity.getTotal(), "capacityMin 按 room_type.max_capacity 过滤");
        assertEquals("M7BE01-R4", byCapacity.getRecords().get(0).getName());

        PageResult<BrowseRoomVO> miss = roomService.browseStoreRooms(dto(null, 50));
        assertEquals(0, miss.getTotal());
        assertTrue(miss.getRecords().isEmpty());
    }

    @Test
    void browseListPaginates() {
        RoomQueryDTO dto = dto(null, null);
        dto.setSize(1);

        PageResult<BrowseRoomVO> result = roomService.browseStoreRooms(dto);

        assertEquals(2, result.getTotal());
        assertEquals(1, result.getRecords().size());
        assertEquals(1, result.getPage());
        assertEquals(1, result.getSize());
    }

    @Test
    void browseDetailReturnsMealsAndRejectsNonEnabledRoom() {
        BrowseRoomVO vo = roomService.browseRoomDetail(enabledSmallRoomId);
        assertEquals("M7BE01-R1", vo.getName());
        assertEquals(Set.of("M7BE01-套餐A", "M7BE01-套餐B"), mealNames(vo));

        BizException disabled = assertThrows(BizException.class,
                () -> roomService.browseRoomDetail(disabledSmallRoomId));
        assertEquals(ResultCode.NOT_FOUND, disabled.getResultCode(), "停用包厢对用户端等同不存在");

        BizException missing = assertThrows(BizException.class,
                () -> roomService.browseRoomDetail(enabledLargeRoomId + 100000L));
        assertEquals(ResultCode.NOT_FOUND, missing.getResultCode());
    }

    private RoomQueryDTO dto(Long roomTypeId, Integer capacityMin) {
        RoomQueryDTO dto = new RoomQueryDTO();
        dto.setStoreId(STORE_ID);
        dto.setRoomTypeId(roomTypeId);
        dto.setCapacityMin(capacityMin);
        dto.setPage(1);
        dto.setSize(10);
        return dto;
    }

    private Long insertRoomType(String name, int minCapacity, int maxCapacity) {
        RoomTypeDO roomType = new RoomTypeDO();
        roomType.setName(name);
        roomType.setMinCapacity(minCapacity);
        roomType.setMaxCapacity(maxCapacity);
        assertEquals(1, roomTypeMapper.insert(roomType));
        return roomType.getId();
    }

    private Long insertRoom(String name, Long roomTypeId, String status) {
        RoomDO room = new RoomDO();
        room.setStoreId(STORE_ID);
        room.setName(name);
        room.setRoomTypeId(roomTypeId);
        room.setStatus(status);
        assertEquals(1, roomMapper.insert(room));
        return room.getId();
    }

    private void insertMeal(String name, String status, Long... roomTypeIds) {
        SetMealDO meal = new SetMealDO();
        meal.setName(name);
        meal.setStatus(status);
        meal.setDurationMinutes(120);
        meal.setPrice(8800L);
        assertEquals(1, setMealMapper.insert(meal));
        for (Long roomTypeId : roomTypeIds) {
            SetMealRoomTypeDO mapping = new SetMealRoomTypeDO();
            mapping.setSetMealId(meal.getId());
            mapping.setRoomTypeId(roomTypeId);
            assertEquals(1, setMealRoomTypeMapper.insert(mapping));
        }
    }

    private BrowseRoomVO find(PageResult<BrowseRoomVO> result, String name) {
        List<BrowseRoomVO> records = result.getRecords();
        return records.stream().filter(vo -> name.equals(vo.getName())).findFirst().orElseThrow();
    }

    private Set<String> mealNames(BrowseRoomVO vo) {
        return vo.getSetMeals().stream().map(SetMealVO::getName).collect(Collectors.toSet());
    }

    private void cleanUp() {
        jdbcTemplate.update(
                "DELETE FROM set_meal_room_type WHERE set_meal_id IN (SELECT id FROM set_meal WHERE name LIKE ?)",
                MARK + "%");
        jdbcTemplate.update("DELETE FROM room WHERE name LIKE ?", MARK + "%");
        jdbcTemplate.update("DELETE FROM set_meal WHERE name LIKE ?", MARK + "%");
        jdbcTemplate.update("DELETE FROM room_type WHERE name LIKE ?", MARK + "%");
    }
}
