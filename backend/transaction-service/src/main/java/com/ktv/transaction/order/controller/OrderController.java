package com.ktv.transaction.order.controller;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.transaction.order.service.OrderService;
import com.ktv.transaction.order.vo.OrderVO;
import com.ktv.transaction.order.vo.PaymentResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @GetMapping
    public Result<PageResult<OrderVO>> pageMyOrders(
            @RequestParam(value = "page", defaultValue = "1") Integer page,
            @RequestParam(value = "size", defaultValue = "10") Integer size,
            @RequestParam(value = "paymentStatus", required = false) String paymentStatus) {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(orderService.pageMyOrders(loginUser.id(), page, size, paymentStatus));
    }

    @GetMapping("/manage")
    public Result<PageResult<OrderVO>> pageManageOrders(
            @RequestParam(value = "page", defaultValue = "1") Integer page,
            @RequestParam(value = "size", defaultValue = "10") Integer size,
            @RequestParam(value = "storeId", required = false) Long storeId,
            @RequestParam(value = "paymentStatus", required = false) String paymentStatus) {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(orderService.pageManageOrders(loginUser, page, size, storeId, paymentStatus));
    }

    @GetMapping("/{id}")
    public Result<OrderVO> getMyOrder(@PathVariable("id") Long id) {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(orderService.getMyOrder(loginUser.id(), id));
    }

    @PostMapping("/{id}/pay")
    public Result<PaymentResultVO> pay(@PathVariable("id") Long id) {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(orderService.payOrder(loginUser.id(), id));
    }

    private static UserContext.LoginUser requireLogin() {
        // 身份由网关验签后通过 X-Account-Id 注入；直连时的空身份做防御性 401
        UserContext.LoginUser loginUser = UserContext.get();
        if (loginUser == null || loginUser.id() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return loginUser;
    }
}