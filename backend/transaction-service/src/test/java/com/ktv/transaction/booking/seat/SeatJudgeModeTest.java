package com.ktv.transaction.booking.seat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 座位判定枚举解析：当前取值 db / lua（枚举名 DB / LUA），旧值 sql 兼容映射 DB，
 * 非法值回落 DB。
 */
@DisplayName("SeatJudgeMode 解析")
class SeatJudgeModeTest {

    @Test
    @DisplayName("SeatJudgeMode 解析：db/lua 大小写不敏感，旧值 sql 兼容 DB，日志值固定小写")
    void seatJudgeModeParsesAndExposesLogValue() {
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse("db"));
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse(" DB "));
        assertEquals(SeatJudgeMode.LUA, SeatJudgeMode.parse("lua"));
        assertEquals(SeatJudgeMode.LUA, SeatJudgeMode.parse(" LUA "));
        // 旧配置值 sql 兼容映射 DB（静默兼容，不报错）
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse("sql"));
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse(" SQL "));

        assertEquals("db", SeatJudgeMode.DB.logValue());
        assertEquals("lua", SeatJudgeMode.LUA.logValue());
        assertEquals(2, SeatJudgeMode.values().length, "V3 只保留 DB / LUA 两模式");
    }

    @Test
    @DisplayName("非法/空配置回落 DB（含已删除的 lua_shadow）")
    void illegalSeatJudgeModeFallsBackToDb() {
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse("bogus"));
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse("lua_shadow"));
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse(""));
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse(null));
    }

    @Test
    @DisplayName("仅保留 DB / LUA 两模式，旧值 sql 与 lua_shadow 均回落 DB")
    void onlyDbAndLuaRemainAndLegacyValuesFallBack() {
        assertEquals(2, SeatJudgeMode.values().length);
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse("sql"));
        assertEquals(SeatJudgeMode.DB, SeatJudgeMode.parse("lua_shadow"));
    }
}
