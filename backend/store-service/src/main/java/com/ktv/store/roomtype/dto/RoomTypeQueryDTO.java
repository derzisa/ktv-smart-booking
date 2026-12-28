package com.ktv.store.roomtype.dto;

import lombok.Getter;
import lombok.Setter;

/** 包厢类型查询入参（按契约返回数组，不分页；name 模糊筛选） */
@Getter
@Setter
public class RoomTypeQueryDTO {

    private String name;
}