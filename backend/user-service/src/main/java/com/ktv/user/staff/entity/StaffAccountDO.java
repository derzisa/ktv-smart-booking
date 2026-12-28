package com.ktv.user.staff.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("staff_account")
public class StaffAccountDO {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String phone;
    private String password;   // BCrypt 哈希
    private String name;
    private Integer role;      // 1 总部 2 门店
    private Long storeId;      // 仅 role=2
    private String status;     // ACTIVE / DISABLED
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}