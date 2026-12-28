package com.ktv.ai.model.vo.proposal;

import com.ktv.ai.model.vo.chat.AiChatResponse;
import com.ktv.common.config.JacksonConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proposal JSON 契约测试：按 ktv-common JacksonConfig（Long→String、金额整数、时间 +08:00 ISO）
 * 断言 BOOK / CANCEL proposal 与 openapi v4.4.0 / 前端 types/ai.ts 完全一致。
 */
@DisplayName("Proposal JSON 契约（openapi v4.4.0 / types/ai.ts）")
class AiProposalJsonTest {

    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(new JacksonConfig().ktvJacksonModule())
            .build();

    @Test
    @DisplayName("BOOK proposal：字段/类型（payableAmount 整数、时间 +08:00 ISO、confirmToken 字符串）")
    void bookProposalJsonMatchesContract() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 23, 20, 0);
        LocalDateTime expiresAt = LocalDateTime.of(2026, 12, 22, 2, 30, 0);
        AiBookProposal proposal = AiBookProposal.of("tok-1", expiresAt, new AiBookProposalSummary(
                "西湖店", "V01", "小包", "2小时套餐", start, start.plusMinutes(120), 120, 12800L));

        String json = mapper.writeValueAsString(new AiChatResponse("sess-1", "已生成预约确认信息", proposal));
        @SuppressWarnings("unchecked")
        Map<String, Object> root = mapper.readValue(json, Map.class);
        assertEquals("sess-1", root.get("sessionId"));
        assertEquals("已生成预约确认信息", root.get("reply"));

        @SuppressWarnings("unchecked")
        Map<String, Object> p = (Map<String, Object>) root.get("proposal");
        assertEquals("BOOK", p.get("type"));
        assertEquals("tok-1", p.get("confirmToken"));
        assertEquals("2026-12-22T02:30:00+08:00", p.get("expiresAt"));

        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) p.get("summary");
        assertEquals("西湖店", summary.get("storeName"));
        assertEquals("V01", summary.get("roomName"));
        assertEquals("小包", summary.get("roomTypeName"));
        assertEquals("2小时套餐", summary.get("setMealName"));
        assertEquals("2026-12-23T20:00:00+08:00", summary.get("startTime"));
        assertEquals("2026-12-23T22:00:00+08:00", summary.get("endTime"));
        assertEquals(120, summary.get("durationMinutes"));
        // 金额必须是 JSON 数字整数，不能被全局 Long→String 转成字符串
        assertInstanceOf(Number.class, summary.get("payableAmount"));
        assertEquals(12800L, ((Number) summary.get("payableAmount")).longValue());
        assertTrue(json.contains("\"payableAmount\":12800"));
        assertFalse(json.contains("\"payableAmount\":\"12800\""));
    }

    @Test
    @DisplayName("CANCEL proposal：bookingId 输出字符串、时间 +08:00 ISO、字段与 openapi 一致")
    void cancelProposalJsonMatchesContract() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 23, 20, 0);
        LocalDateTime expiresAt = LocalDateTime.of(2026, 12, 22, 2, 30, 0);
        AiCancelProposal proposal = AiCancelProposal.of("tok-2", expiresAt, new AiCancelProposalSummary(
                9001L, "BK9001", "西湖店", "V01", start, "PENDING_PAYMENT"));

        String json = mapper.writeValueAsString(new AiChatResponse("sess-2", "已生成取消确认信息", proposal));
        @SuppressWarnings("unchecked")
        Map<String, Object> root = mapper.readValue(json, Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> p = (Map<String, Object>) root.get("proposal");
        assertEquals("CANCEL", p.get("type"));
        assertEquals("tok-2", p.get("confirmToken"));
        assertEquals("2026-12-22T02:30:00+08:00", p.get("expiresAt"));

        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) p.get("summary");
        // bookingId 按 openapi string 输出
        assertEquals("9001", summary.get("bookingId"));
        assertTrue(json.contains("\"bookingId\":\"9001\""));
        assertEquals("BK9001", summary.get("bookingNo"));
        assertEquals("西湖店", summary.get("storeName"));
        assertEquals("V01", summary.get("roomName"));
        assertEquals("2026-12-23T20:00:00+08:00", summary.get("startTime"));
        assertEquals("PENDING_PAYMENT", summary.get("bookingStatus"));
    }

    @Test
    @DisplayName("无 proposal 时 AiChatResponse.proposal 输出 null")
    void chatResponseWithoutProposalSerializesNull() {
        String json = mapper.writeValueAsString(new AiChatResponse("sess-3", "普通回复", null));
        @SuppressWarnings("unchecked")
        Map<String, Object> root = mapper.readValue(json, Map.class);
        assertTrue(root.containsKey("proposal"));
        assertNull(root.get("proposal"));
    }
}
