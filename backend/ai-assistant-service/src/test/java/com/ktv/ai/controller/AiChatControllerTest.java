package com.ktv.ai.controller;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.web.GlobalExceptionHandler;
import com.ktv.ai.model.dto.chat.AiChatRequest;
import com.ktv.ai.model.vo.chat.AiChatResponse;
import com.ktv.ai.service.AiChatService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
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
 * AiChatController 单测：POST /api/ai/chat 的登录、参数校验、响应壳与错误码 HTTP 映射。
 */
@DisplayName("AiChatController POST /api/ai/chat")
class AiChatControllerTest {

    private static final long CUSTOMER_ID = 7001L;

    private AiChatService aiChatService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        aiChatService = mock(AiChatService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AiChatController(aiChatService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        UserContext.set(new UserContext.LoginUser(CUSTOMER_ID, "CUSTOMER", null, null));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("成功：200 + {sessionId, reply, proposal=null}，customerId 取 UserContext")
    void successReturnsChatResponse() throws Exception {
        when(aiChatService.chat(eq(CUSTOMER_ID), any(AiChatRequest.class)))
                .thenReturn(new AiChatResponse("sess-1", "你好，请告诉我时间", null));

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"帮我找KTV\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.sessionId").value("sess-1"))
                .andExpect(jsonPath("$.data.reply").value("你好，请告诉我时间"))
                .andExpect(jsonPath("$.data.proposal").value(nullValue()));

        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatService).chat(eq(CUSTOMER_ID), captor.capture());
        assertEquals("帮我找KTV", captor.getValue().getMessage());
        assertEquals(null, captor.getValue().getSessionId());
    }

    @Test
    @DisplayName("sessionId 透传：请求体 sessionId 原样交给 Service")
    void sessionIdPassedThrough() throws Exception {
        when(aiChatService.chat(eq(CUSTOMER_ID), any(AiChatRequest.class)))
                .thenReturn(new AiChatResponse("sess-1", "继续", null));

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sessionId\":\"sess-1\",\"message\":\"继续\"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatService).chat(eq(CUSTOMER_ID), captor.capture());
        assertEquals("sess-1", captor.getValue().getSessionId());
        assertEquals("继续", captor.getValue().getMessage());
    }

    @Test
    @DisplayName("未登录：401 + 40101，不调用 Service")
    void unauthenticatedReturns40101() throws Exception {
        UserContext.clear();

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"你好\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        verifyNoInteractions(aiChatService);
    }

    @Test
    @DisplayName("参数校验：message 空白或超 500 → 400 + 40001，不调用 Service")
    void invalidMessageReturns40001() throws Exception {
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        String tooLong = "a".repeat(501);
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        verifyNoInteractions(aiChatService);
    }

    @Test
    @DisplayName("错误码 HTTP 映射：50301→503、42901→429、40302→403")
    void serviceErrorsMapToHttpStatus() throws Exception {
        when(aiChatService.chat(eq(CUSTOMER_ID), any(AiChatRequest.class)))
                .thenThrow(new BizException(ResultCode.AI_UNAVAILABLE));
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"你好\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(50301));

        when(aiChatService.chat(eq(CUSTOMER_ID), any(AiChatRequest.class)))
                .thenThrow(new BizException(ResultCode.RATE_LIMITED));
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"你好\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42901));

        when(aiChatService.chat(eq(CUSTOMER_ID), any(AiChatRequest.class)))
                .thenThrow(new BizException(ResultCode.DATA_SCOPE_DENIED));
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"你好\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
    }

    @Test
    @DisplayName("chat 请求带 turnId 正常透传；超长 turnId → 400/40001")
    void chatTurnIdPassedThroughAndTooLongRejected() throws Exception {
        when(aiChatService.chat(eq(CUSTOMER_ID), any(AiChatRequest.class)))
                .thenReturn(new AiChatResponse("sess-1", "回复", null, null));

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":\"turn-1\",\"message\":\"你好\"}"))
                .andExpect(status().isOk());
        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatService).chat(eq(CUSTOMER_ID), captor.capture());
        assertEquals("turn-1", captor.getValue().getTurnId());

        when(aiChatService.chat(eq(CUSTOMER_ID), any(AiChatRequest.class)))
                .thenThrow(new BizException(ResultCode.PARAM_ERROR, "turnId 长度不能超过64"));
        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":\"" + "t".repeat(65) + "\",\"message\":\"你好\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    // ==================== POST /api/ai/chat/cancel ====================

    @Test
    @DisplayName("cancel 成功：200 + data=null，customerId 取 UserContext，turnId 透传；sessionId 可选")
    void cancelSuccessReturns200WithNullData() throws Exception {
        mockMvc.perform(post("/api/ai/chat/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":\"turn-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").value(nullValue()));
        verify(aiChatService).cancel(CUSTOMER_ID, "turn-1");

        mockMvc.perform(post("/api/ai/chat/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":\"turn-2\",\"sessionId\":\"sess-1\"}"))
                .andExpect(status().isOk());
        verify(aiChatService).cancel(CUSTOMER_ID, "turn-2");
    }

    @Test
    @DisplayName("cancel 未登录：401 + 40101，不调用 Service")
    void cancelUnauthenticatedReturns40101() throws Exception {
        UserContext.clear();

        mockMvc.perform(post("/api/ai/chat/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":\"turn-1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        verifyNoInteractions(aiChatService);
    }

    @Test
    @DisplayName("cancel 参数校验：turnId 缺失/空白/超 64 → 400 + 40001，不调用 Service")
    void cancelInvalidTurnIdReturns40001() throws Exception {
        mockMvc.perform(post("/api/ai/chat/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/ai/chat/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/ai/chat/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":\"" + "t".repeat(65) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        verifyNoInteractions(aiChatService);
    }

    @Test
    @DisplayName("cancel 错误映射：开关关闭/Redis 异常 50301 → 503")
    void cancelServiceErrorsMapTo503() throws Exception {
        org.mockito.Mockito.doThrow(new BizException(ResultCode.AI_UNAVAILABLE))
                .when(aiChatService).cancel(eq(CUSTOMER_ID), eq("turn-1"));

        mockMvc.perform(post("/api/ai/chat/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"turnId\":\"turn-1\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(50301));
    }
}
