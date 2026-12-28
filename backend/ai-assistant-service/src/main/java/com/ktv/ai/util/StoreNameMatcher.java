package com.ktv.ai.util;

import java.util.HashMap;
import java.util.Map;

/**
 * 门店名归一化与相似度打分（纯函数，无外部依赖）。
 *
 * <p>规则：
 * 1. 编号保护：keyword 与门店名都带数字且数字不相等 → 直接返回 -1（丢弃该候选，防 1店/2店 串店）；
 * 2. 归一化：全角转半角，去空白、常见标点与所有数字，英文转小写；
 * 3. 归一化后相等 → 100；互相包含且较短串长度 ≥2 → 80 + 较短/较长×20；
 * 4. 其余按字符二元组 Dice 相似度 ×100（任一方长度 &lt;2 → 0）。
 */
public final class StoreNameMatcher {

    /** 归一化时忽略的常见分隔标点（全角标点会先转成半角，故只需列半角与中文顿号等）。 */
    private static final String IGNORED_PUNCTUATION = "-—–_·、,.()";

    private StoreNameMatcher() {
    }

    /** 门店名相似度打分（0~100；-1 表示编号冲突应丢弃）。 */
    public static int similarityScore(String keyword, String storeName) {
        String keywordDigits = extractDigits(keyword);
        String storeDigits = extractDigits(storeName);
        if (hasConflictingNumber(keywordDigits, storeDigits)) {
            return -1;
        }

        String normalizedKeyword = normalizeStoreName(keyword);
        String normalizedStoreName = normalizeStoreName(storeName);
        if (normalizedKeyword.isEmpty() || normalizedStoreName.isEmpty()) {
            return 0;
        }
        if (normalizedKeyword.equals(normalizedStoreName)) {
            return 100;
        }
        if (isContainmentMatch(normalizedKeyword, normalizedStoreName)) {
            return containmentScore(normalizedKeyword, normalizedStoreName);
        }
        return diceScore(normalizedKeyword, normalizedStoreName);
    }

    /** 归一化：全角转半角，去空白/常见分隔标点/所有数字，英文转小写。 */
    public static String normalizeStoreName(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder normalized = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = toHalfWidth(raw.charAt(i));
            if (Character.isWhitespace(c) || Character.isDigit(c)) {
                continue;
            }
            if (IGNORED_PUNCTUATION.indexOf(c) >= 0) {
                continue;
            }
            normalized.append(toAsciiLowerCase(c));
        }
        return normalized.toString();
    }

    /** 提取数字串（半角/全角数字，按出现顺序拼接；无数字返回空串）。 */
    public static String extractDigits(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = toHalfWidth(raw.charAt(i));
            if (c >= '0' && c <= '9') {
                digits.append(c);
            }
        }
        return digits.toString();
    }

    /** 字符二元组 Dice 系数 × 100：2×公共二元组数 / (A 二元组数 + B 二元组数)；任一方长度 &lt;2 返回 0。 */
    public static int diceScore(String a, String b) {
        if (a == null || b == null || a.length() < 2 || b.length() < 2) {
            return 0;
        }
        Map<String, Integer> remainingCountsOfA = countBigrams(a);
        int commonBigrams = countCommonBigrams(remainingCountsOfA, b);
        int totalBigrams = (a.length() - 1) + (b.length() - 1);
        return (int) Math.round(100.0 * 2 * commonBigrams / totalBigrams);
    }

    /** 编号保护：两边都带数字且数字不相等时视为编号冲突。 */
    private static boolean hasConflictingNumber(String keywordDigits, String storeDigits) {
        if (keywordDigits.isEmpty() || storeDigits.isEmpty()) {
            return false;
        }
        return !keywordDigits.equals(storeDigits);
    }

    /** 互相包含判定：较短串长度至少 2，且一方包含另一方。 */
    private static boolean isContainmentMatch(String left, String right) {
        int shorterLength = Math.min(left.length(), right.length());
        if (shorterLength < 2) {
            return false;
        }
        return left.contains(right) || right.contains(left);
    }

    /** 包含分：80 + 较短/较长×20（四舍五入）。 */
    private static int containmentScore(String left, String right) {
        int shorterLength = Math.min(left.length(), right.length());
        int longerLength = Math.max(left.length(), right.length());
        return 80 + (int) Math.round(20.0 * shorterLength / longerLength);
    }

    /** 统计字符串中每个字符二元组出现的次数。 */
    private static Map<String, Integer> countBigrams(String text) {
        Map<String, Integer> counts = new HashMap<>();
        for (int i = 0; i < text.length() - 1; i++) {
            String bigram = text.substring(i, i + 2);
            counts.merge(bigram, 1, Integer::sum);
        }
        return counts;
    }

    /** 统计另一串与给定二元组计数的公共个数（同一二元组按出现次数匹配，不重复计数）。 */
    private static int countCommonBigrams(Map<String, Integer> remainingCounts, String text) {
        int common = 0;
        for (int i = 0; i < text.length() - 1; i++) {
            String bigram = text.substring(i, i + 2);
            Integer remaining = remainingCounts.get(bigram);
            if (remaining == null || remaining <= 0) {
                continue;
            }
            common++;
            remainingCounts.put(bigram, remaining - 1);
        }
        return common;
    }

    /** ASCII 大写字母转小写，其他字符原样返回。 */
    private static char toAsciiLowerCase(char c) {
        if (c >= 'A' && c <= 'Z') {
            return (char) (c + ('a' - 'A'));
        }
        return c;
    }

    /** 全角 ASCII 字符转半角。 */
    private static char toHalfWidth(char c) {
        if (c >= '\uFF01' && c <= '\uFF5E') {
            return (char) (c - 0xFEE0);
        }
        return c;
    }
}
