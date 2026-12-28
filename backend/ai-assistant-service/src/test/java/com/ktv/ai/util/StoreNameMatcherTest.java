package com.ktv.ai.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 门店名归一化与相似度打分单测：去数字/符号/空白、全角转半角、包含分、Dice、编号冲突 -1。 */
@DisplayName("StoreNameMatcher 归一化与打分")
class StoreNameMatcherTest {

    @Test
    @DisplayName("模糊打分/归一化单元：去数字/符号/空白、全角转半角、包含分、Dice、编号冲突 -1")
    void fuzzyNormalizeAndScoreUnit() {
        assertEquals("星洲星河广场店", StoreNameMatcher.normalizeStoreName(" 星洲 - 星河广场１店 "));
        assertEquals("xxktv", StoreNameMatcher.normalizeStoreName("ＸＸ-KTV"));
        assertEquals("112", StoreNameMatcher.extractDigits("１１２星洲-星河广场店"));
        assertEquals(100, StoreNameMatcher.similarityScore("112星洲-星河广场店", "星洲-星河广场店"));
        // 包含分：80 + round(20 * 4 / 7) = 91
        assertEquals(91, StoreNameMatcher.similarityScore("星河广场", "星洲-星河广场店"));
        assertEquals(-1, StoreNameMatcher.similarityScore("XX-星河广场2店", "XX-星河广场1店"));
        assertTrue(StoreNameMatcher.diceScore("星悦ktv", "星洲星河广场店") < 50);
        assertEquals(0, StoreNameMatcher.diceScore("火", "星洲星河广场店"));
    }
}
