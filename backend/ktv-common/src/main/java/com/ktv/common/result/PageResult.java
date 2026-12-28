package com.ktv.common.result;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * 统一分页出参：{ records, total, page, size }。
 * 放在 common，供各服务复用；不要直接返回 MyBatis-Plus 的 IPage（字段是 current 且夹带多余字段）。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> {
    private List<T> records;
    private long total;
    private long page;
    private long size;
}