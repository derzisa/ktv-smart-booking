package com.ktv.transaction.util;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;

/**
 * 查列表之前要做的检查：登录了没有、页码和每页条数合不合法。
 * 预约和订单的列表查询都要用，规则只写在这里一份。
 */
public final class PageSupport {

    // 工具类，不需要创建对象
    private PageSupport() {
    }

    /** 没有顾客 ID 就当没登录，抛 40101。 */
    public static void checkLoggedIn(Long customerId) {
        if (customerId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
    }

    /**
     * 检查页码，返回能用的页码。
     * 没传按第 1 页；小于 1 抛 40001。
     */
    public static int checkPage(Integer page) {
        int value = page == null ? 1 : page;
        if (value < 1) {
            throw new BizException(ResultCode.PARAM_ERROR);
        }
        return value;
    }

    /**
     * 检查每页条数，返回能用的条数。
     * 没传按每页 10 条；不在 1 到 100 之间抛 40001。
     */
    public static int checkPageSize(Integer size) {
        int value = size == null ? 10 : size;
        if (value < 1 || value > 100) {
            throw new BizException(ResultCode.PARAM_ERROR);
        }
        return value;
    }

    /** 算这一页要跳过多少行：第 3 页、每页 10 条，就跳过前 20 行。 */
    public static long rowsToSkip(int page, int size) {
        return (long) (page - 1) * size;
    }
}
