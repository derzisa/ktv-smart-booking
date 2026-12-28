package com.ktv.store.room.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * 包厢局部更新入参（PATCH：只传要改的字段；不做 @NotBlank/@NotNull）。
 */
@Getter
@Setter
public class RoomUpdateDTO {

    private Long storeId;

    @Size(max = 32, message = "包厢名不能超过32个字符")
    private String name;

    private Long roomTypeId;

    @Pattern(regexp = "ENABLED|DISABLED|MAINTENANCE", message = "包厢状态只能是 ENABLED/DISABLED/MAINTENANCE")
    private String status;

    @Size(max = 255, message = "备注不能超过255个字符")
    private String remark;
}