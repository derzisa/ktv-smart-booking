package com.ktv.store.room.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 包厢表实体（对应 room 表）；store_id / room_type_id 为逻辑关联，不建外键。 */
@Getter
@Setter
@TableName("room")
public class RoomDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long storeId;
    private String name;
    private Long roomTypeId;
    private String status;      // ENABLED / DISABLED / MAINTENANCE
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}