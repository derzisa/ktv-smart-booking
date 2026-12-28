package com.ktv.transaction.mapping;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.entity.RoomBookingGuardDO;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.mapper.RoomBookingGuardMapper;
import com.ktv.transaction.device.entity.DeviceEventDO;
import com.ktv.transaction.device.mapper.DeviceEventMapper;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.mapper.OrderMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V4 DDL ↔ DO/Mapper 机械映射测试；不连库、不执行任何业务 SQL。 */
class EntityMappingTest {

    @BeforeEach
    void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "test");
        TableInfoHelper.initTableInfo(assistant, BookingDO.class);
        TableInfoHelper.initTableInfo(assistant, OrderDO.class);
        TableInfoHelper.initTableInfo(assistant, RoomBookingGuardDO.class);
        TableInfoHelper.initTableInfo(assistant, DeviceEventDO.class);
    }

    @Test
    void bookingColumnsMatchV4() {
        TableInfo info = TableInfoHelper.getTableInfo(BookingDO.class);
        assertNotNull(info);
        assertEquals("booking", info.getTableName());
        assertEquals("id", info.getKeyColumn());
        assertEquals(IdType.ASSIGN_ID, info.getIdType());
        assertEquals(Set.of(
                "id", "booking_no", "customer_id", "store_id", "store_name", "room_id", "room_name",
                "room_type_id", "room_type_name", "set_meal_id", "set_meal_name", "package_price",
                "duration_minutes", "start_time", "end_time", "booking_status", "expires_at",
                "created_at", "updated_at", "deleted"
        ), allColumns(info));
        assertMapper(BookingMapper.class, BookingDO.class);
    }

    @Test
    void orderColumnsMatchV4() {
        TableInfo info = TableInfoHelper.getTableInfo(OrderDO.class);
        assertNotNull(info);
        assertEquals("orders", info.getTableName());
        assertEquals("id", info.getKeyColumn());
        assertEquals(IdType.ASSIGN_ID, info.getIdType());
        assertEquals(Set.of(
                "id", "order_no", "booking_id", "customer_id", "total_amount", "payable_amount",
                "paid_amount", "payment_status", "payment_channel", "expires_at", "paid_at",
                "created_at", "updated_at", "deleted"
        ), allColumns(info));
        assertMapper(OrderMapper.class, OrderDO.class);
    }

    @Test
    void guardUsesRoomIdAsInputPrimaryKey() {
        TableInfo info = TableInfoHelper.getTableInfo(RoomBookingGuardDO.class);
        assertNotNull(info);
        assertEquals("room_booking_guard", info.getTableName());
        assertEquals("room_id", info.getKeyColumn());
        assertEquals("roomId", info.getKeyProperty());
        assertEquals(IdType.INPUT, info.getIdType());
        assertEquals(Set.of("room_id", "created_at", "updated_at", "deleted"), allColumns(info));
        assertMapper(RoomBookingGuardMapper.class, RoomBookingGuardDO.class);
    }

    @Test
    void deviceEventColumnsMatchV4() {
        TableInfo info = TableInfoHelper.getTableInfo(DeviceEventDO.class);
        assertNotNull(info);
        assertEquals("device_event", info.getTableName());
        assertEquals("id", info.getKeyColumn());
        assertEquals(IdType.ASSIGN_ID, info.getIdType());
        assertEquals(Set.of(
                "id", "booking_id", "room_id", "event_type", "event_status", "idempotency_key",
                "occurred_at", "created_at", "updated_at", "deleted"
        ), allColumns(info));
        assertMapper(DeviceEventMapper.class, DeviceEventDO.class);
    }

    private Set<String> allColumns(TableInfo info) {
        Set<String> columns = info.getFieldList().stream()
                .map(TableFieldInfo::getColumn)
                .collect(Collectors.toCollection(HashSet::new));
        columns.add(info.getKeyColumn());
        return columns;
    }

    private void assertMapper(Class<?> mapperType, Class<?> entityType) {
        assertTrue(mapperType.isAnnotationPresent(Mapper.class));
        assertTrue(BaseMapper.class.isAssignableFrom(mapperType));
        assertEquals(entityType, TableInfoHelper.getTableInfo(entityType).getEntityType());
    }
}