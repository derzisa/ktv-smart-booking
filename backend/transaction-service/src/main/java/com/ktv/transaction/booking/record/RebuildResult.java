package com.ktv.transaction.booking.record;

/**
 * 重建结果：DB 有效占用行数、写入条数、涉及包厢数、Redis 与 DB 差异条数（必须为 0 才算校准成功）。
 */
public record RebuildResult(int dbRows, int written, int rooms, int divergence) {
}
