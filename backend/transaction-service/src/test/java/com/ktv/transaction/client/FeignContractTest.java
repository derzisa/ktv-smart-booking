package com.ktv.transaction.client;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import com.ktv.transaction.config.FeignConfig;
import com.ktv.transaction.util.FeignResponses;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Feign 路径/参数/超时契约测试；防止后续重构悄悄改坏 store-service 调用。 */
class FeignContractTest {

    @Test
    void clientServiceNamesAndTimeoutAreCorrect() {
        assertEquals("store-service", StoreReadClient.class.getAnnotation(FeignClient.class).name());
        assertEquals("store-service", RoomReadClient.class.getAnnotation(FeignClient.class).name());
        assertEquals("store-service", RoomTypeReadClient.class.getAnnotation(FeignClient.class).name());
        assertEquals("store-service", SetMealReadClient.class.getAnnotation(FeignClient.class).name());

        for (Class<?> type : java.util.List.of(StoreReadClient.class, RoomReadClient.class,
                RoomTypeReadClient.class, SetMealReadClient.class)) {
            FeignClient client = type.getAnnotation(FeignClient.class);
            assertEquals(FeignConfig.class, client.configuration()[0]);
            assertEquals("", client.url(), "只能通过 Nacos 服务名发现，不能硬编码地址");
        }

        FeignConfig feignConfig = new FeignConfig();
        feign.Request.Options options = feignConfig.feignRequestOptions();
        assertEquals(2000, options.connectTimeoutMillis());
        assertEquals(3000, options.readTimeoutMillis());
    }

    @Test
    void detailPathsAndPathVariableNamesMatchStoreControllers() throws Exception {
        assertPath(StoreReadClient.class, "getById", Long.class, "/api/stores/{id}", "id");
        assertPath(RoomReadClient.class, "getById", Long.class, "/api/rooms/{id}", "id");
        assertPath(RoomTypeReadClient.class, "getById", Long.class, "/api/room-types/{id}", "id");
        assertPath(SetMealReadClient.class, "getById", Long.class, "/api/packages/{id}", "id");
    }

    @Test
    void pagePathAndActualAcceptedParametersMatchStoreControllers() throws Exception {
        Method roomPage = RoomReadClient.class.getMethod("page", Long.class, Integer.class, Integer.class,
                Long.class, String.class, Integer.class);
        assertArrayEquals(new String[]{"/api/rooms"}, roomPage.getAnnotation(GetMapping.class).value());
        assertArrayEquals(new String[]{"storeId", "page", "size", "roomTypeId", "status", "capacityMin"},
                requestParams(roomPage));
    }

    @Test
    void requiredAndOptionalParametersAreExplicit() throws Exception {
        Method roomPage = RoomReadClient.class.getMethod("page", Long.class, Integer.class, Integer.class,
                Long.class, String.class, Integer.class);
        RequestParam[] params = roomPage.getParameters()[0].getAnnotationsByType(RequestParam.class);
        assertTrue(params[0].required());
        assertFalse(roomPage.getParameters()[3].getAnnotation(RequestParam.class).required());
        assertFalse(roomPage.getParameters()[4].getAnnotation(RequestParam.class).required());
        assertFalse(roomPage.getParameters()[5].getAnnotation(RequestParam.class).required());
    }

    @Test
    void requireDataRejectsNullBusinessFailureAndNullPayload() {
        assertEquals("ok", FeignResponses.requireData(Result.ok("ok"), "资源"));
        assertThrows(BizException.class, () -> FeignResponses.requireData(null, "资源"));
        assertThrows(BizException.class,
                () -> FeignResponses.requireData(Result.fail(ResultCode.SYSTEM_ERROR), "资源"));
        assertThrows(BizException.class, () -> FeignResponses.requireData(Result.ok(), "资源"));

        BizException ex = assertThrows(BizException.class,
                () -> FeignResponses.requireData(Result.ok(), "门店"));
        assertEquals(ResultCode.SYSTEM_ERROR, ex.getResultCode());
        assertEquals("读取门店失败", ex.getMessage());
    }

    private void assertPath(Class<?> type, String methodName, Class<?> argType,
                            String expectedPath, String variable) throws Exception {
        Method method = type.getMethod(methodName, argType);
        assertArrayEquals(new String[]{expectedPath}, method.getAnnotation(GetMapping.class).value());
        PathVariable pathVariable = method.getParameters()[0].getAnnotation(PathVariable.class);
        assertEquals(variable, pathVariable.value());
    }

    private String[] requestParams(Method method) {
        return Arrays.stream(method.getParameters())
                .map(p -> p.getAnnotation(RequestParam.class).value())
                .toArray(String[]::new);
    }
}