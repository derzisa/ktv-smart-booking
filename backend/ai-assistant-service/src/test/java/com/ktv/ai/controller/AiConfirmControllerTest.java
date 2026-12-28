package com.ktv.ai.controller;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import com.ktv.common.web.GlobalExceptionHandler;
import com.ktv.ai.model.dto.chat.AiConfirmRequest;
import com.ktv.ai.model.vo.client.BookingCreationAcceptedVO;
import com.ktv.ai.model.vo.client.BookingCreatedVO;
import com.ktv.ai.service.AiConfirmService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AiConfirmController 单测：POST /api/ai/confirm 的登录、参数校验、200/202 透传与错误码 HTTP 映射。
 */
@DisplayName("AiConfirmController POST /api/ai/confirm")
class AiConfirmControllerTest {

    private static final long CUSTOMER_ID = 7001L;

    private AiConfirmService aiConfirmService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        aiConfirmService = mock(AiConfirmService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AiConfirmController(aiConfirmService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        UserContext.set(new UserContext.LoginUser(CUSTOMER_ID, "CUSTOMER", null, null));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("BOOK sync：200 + BookingCreatedVO，customerId 取 UserContext")
    void bookSyncReturns200() throws Exception {
        BookingCreatedVO vo = BookingCreatedVO.builder().bookingId(1001L).bookingNo("BK1001").build();
        when(aiConfirmService.confirm(eq(CUSTOMER_ID), any(AiConfirmRequest.class)))
                .thenReturn(ResponseEntity.ok(Result.ok(vo)));

        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmToken\":\"tok-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").exists());

        ArgumentCaptor<AiConfirmRequest> captor = ArgumentCaptor.forClass(AiConfirmRequest.class);
        verify(aiConfirmService).confirm(eq(CUSTOMER_ID), captor.capture());
        assertEquals("tok-1", captor.getValue().getConfirmToken());
    }

    @Test
    @DisplayName("BOOK async：202 + BookingCreationAcceptedVO.pending(reservationId)")
    void bookAsyncReturns202() throws Exception {
        when(aiConfirmService.confirm(eq(CUSTOMER_ID), any(AiConfirmRequest.class)))
                .thenReturn(ResponseEntity.status(HttpStatus.ACCEPTED)
                        .body(Result.ok(BookingCreationAcceptedVO.pending("9001"))));

        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmToken\":\"tok-2\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.reservationId").value("9001"))
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    @DisplayName("CANCEL：200 + data=null")
    void cancelReturns200DataNull() throws Exception {
        when(aiConfirmService.confirm(eq(CUSTOMER_ID), any(AiConfirmRequest.class)))
                .thenReturn(ResponseEntity.ok(Result.ok()));

        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmToken\":\"tok-3\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    @DisplayName("未登录：401/40101；token 空白/缺失：400/40001，不调用 Service")
    void unauthenticatedAndInvalidRequest() throws Exception {
        UserContext.clear();
        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmToken\":\"tok-1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        verifyNoInteractions(aiConfirmService);

        UserContext.set(new UserContext.LoginUser(CUSTOMER_ID, "CUSTOMER", null, null));
        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmToken\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        verifyNoInteractions(aiConfirmService);
    }

    @Test
    @DisplayName("错误码 HTTP 映射：40302→403、40903→409、50301→503")
    void serviceErrorsMapToHttpStatus() throws Exception {
        when(aiConfirmService.confirm(eq(CUSTOMER_ID), any(AiConfirmRequest.class)))
                .thenThrow(new BizException(ResultCode.DATA_SCOPE_DENIED));
        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmToken\":\"tok-1\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));

        when(aiConfirmService.confirm(eq(CUSTOMER_ID), any(AiConfirmRequest.class)))
                .thenThrow(new BizException(ResultCode.DUPLICATE_SUBMIT, "确认已失效或已处理，请重新发起"));
        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmToken\":\"tok-1\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40903))
                .andExpect(jsonPath("$.message").value("确认已失效或已处理，请重新发起"));

        when(aiConfirmService.confirm(eq(CUSTOMER_ID), any(AiConfirmRequest.class)))
                .thenThrow(new BizException(ResultCode.AI_UNAVAILABLE));
        mockMvc.perform(post("/api/ai/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmToken\":\"tok-1\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(50301));
    }
}
