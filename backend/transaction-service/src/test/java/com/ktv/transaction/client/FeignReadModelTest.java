package com.ktv.transaction.client;

import com.ktv.common.config.JacksonConfig;
import com.ktv.common.result.Result;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.RoomTypeReadDTO;
import com.ktv.transaction.client.dto.SetMealReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** 用 store-service 的响应形状验证 Feign 最小读取模型能正确反序列化。 */
class FeignReadModelTest {

    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(new JacksonConfig().ktvJacksonModule())
            .build();

    @Test
    void storeResponseDecodes() {
        String json = """
                {"code":0,"message":"OK","data":{
                  "id":"1001","name":"示例广场店","status":"OPEN",
                  "openTime":"10:00:00","closeTime":"04:00:00"
                }}
                """;
        Result<StoreReadDTO> result = mapper.readValue(json,
                mapper.getTypeFactory().constructParametricType(Result.class, StoreReadDTO.class));

        assertEquals(0, result.getCode());
        StoreReadDTO store = result.getData();
        assertNotNull(store);
        assertEquals(1001L, store.getId());
        assertEquals(LocalTime.of(10, 0), store.getOpenTime());
    }

    @Test
    void roomResponseDecodesJoinFields() {
        String json = """
                {"code":0,"message":"OK","data":{
                  "id":"2001","storeId":"1001",
                  "roomTypeId":"3001","name":"V01","status":"ENABLED",
                  "roomTypeName":"小包","capacity":4,"minCapacity":2,"maxCapacity":4
                }}
                """;
        Result<RoomReadDTO> result = mapper.readValue(json,
                mapper.getTypeFactory().constructParametricType(Result.class, RoomReadDTO.class));

        RoomReadDTO room = result.getData();
        assertNotNull(room);
        assertEquals("小包", room.getRoomTypeName());
        assertEquals(4, room.getCapacity());
        assertEquals(1001L, room.getStoreId());
    }

    @Test
    void roomTypeAndPackageResponsesDecode() {
        String roomTypeJson = """
                {"code":0,"message":"OK","data":{"id":"3001","name":"小包",
                  "minCapacity":2,"maxCapacity":4,"storeId":null}}
                """;
        Result<RoomTypeReadDTO> roomTypeResult = mapper.readValue(roomTypeJson,
                mapper.getTypeFactory().constructParametricType(Result.class, RoomTypeReadDTO.class));
        RoomTypeReadDTO roomType = roomTypeResult.getData();
        assertNotNull(roomType);
        assertEquals(2, roomType.getMinCapacity());
        assertEquals(4, roomType.getMaxCapacity());

        String packageJson = """
                {"code":0,"message":"OK","data":{"id":"4001","name":"3小时套餐",
                  "priceAmount":12800,"durationMinutes":180,"status":"ON_SALE",
                  "roomTypeIds":["3001"]}}
                """;
        Result<SetMealReadDTO> setMealResult = mapper.readValue(packageJson,
                mapper.getTypeFactory().constructParametricType(Result.class, SetMealReadDTO.class));
        SetMealReadDTO setMeal = setMealResult.getData();
        assertNotNull(setMeal);
        assertEquals(12800L, setMeal.getPriceAmount());
        assertEquals(List.of(3001L), setMeal.getRoomTypeIds());
    }
}