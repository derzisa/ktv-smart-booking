package com.ktv.store.store.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** 门店表实体（对应 store 表） */
@Getter
@Setter
@TableName("store")
public class StoreDO {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String name;
    private String province;
    private String city;
    private String district;
    private String address;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String businessStatus;   // OPEN / CLOSED
    private String contactNumber;
    private LocalTime openTime;
    private LocalTime closeTime;     // 小于 openTime 表示营业至次日
    private Integer isArchive;       // 1=退盟归档
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;         // 逻辑删除（yml 已配 logic-delete-field）
}