package com.ktv.user.customer.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 顾客账号，对应 V2__create_user_tables.sql 的 customer_account。 */
@Getter
@Setter
@TableName("customer_account")
public class CustomerAccountDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String phone;

    /** BCrypt 哈希，禁止明文 */
    private String password;

    private String nickname;

    private String avatarUrl;

    /** 预留：微信公众号网页授权 openid，phase 1 不写入 */
    private String wechatOpenid;

    /** ACTIVE / DISABLED */
    private String status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private Integer deleted;
}
