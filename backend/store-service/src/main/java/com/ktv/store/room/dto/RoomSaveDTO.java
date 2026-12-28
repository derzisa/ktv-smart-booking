package com.ktv.store.room.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 包厢新增入参 */
@Getter
@Setter
public class RoomSaveDTO {

    @NotNull(message = "门店ID不能为空")
    private Long storeId;

    @NotBlank(message = "包厢名不能为空")
    @Size(max = 32, message = "包厢名不能超过32个字符")
    private String name;

    @NotNull(message = "包厢类型ID不能为空")
    private Long roomTypeId;

    @NotBlank(message = "包厢状态不能为空")
    @Pattern(regexp = "ENABLED|DISABLED|MAINTENANCE", message = "包厢状态只能是 ENABLED/DISABLED/MAINTENANCE")
    private String status;

    @Size(max = 255, message = "备注不能超过255个字符")
    private String remark;
}