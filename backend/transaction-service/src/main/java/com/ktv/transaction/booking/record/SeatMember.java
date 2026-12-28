package com.ktv.transaction.booking.record;

/**
 * 座位表 member 编解码：固定三段 {@code endMs|id|expiresAtMs}，分隔符固定 {@code |}。
 *
 * <p>正式占位用 {@link #bookedMember}（id=bookingId，非 PENDING 时 expiresAtMs=0）；
 * 临时 hold 用 {@link #holdMember}（id=holdId，第三段为 hold 过期时间）。
 */
public record SeatMember(long endMs, String id, long expiresAtMs) {

    /** member 字段分隔符 */
    public static final char SEPARATOR = '|';

    /** 正式占位 member：{@code {endMs}|{bookingId}|{expiresAtMs}} */
    public static String bookedMember(long endMs, Long bookingId, long expiresAtMs) {
        return endMs + String.valueOf(SEPARATOR) + bookingId + SEPARATOR + expiresAtMs;
    }

    /** 临时 hold member：{@code {endMs}|{holdId}|{expireAtMs}} */
    public static String holdMember(long endMs, String holdId, long expireAtMs) {
        return endMs + String.valueOf(SEPARATOR) + holdId + SEPARATOR + expireAtMs;
    }

    /**
     * 解析 member 为三段；格式不对返回 null，调用方跳过即可（不让脏数据把流程打挂）。
     */
    public static SeatMember parse(String member) {
        if (member == null) {
            return null;
        }
        String[] parts = member.split("\\|");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new SeatMember(Long.parseLong(parts[0]), parts[1], Long.parseLong(parts[2]));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
