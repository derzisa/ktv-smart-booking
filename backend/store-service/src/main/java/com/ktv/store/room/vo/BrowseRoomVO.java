package com.ktv.store.room.vo;

import com.ktv.store.setmeal.vo.SetMealVO;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 用户端包厢浏览出参：包厢 + 房型 + 该房型适用且在售的套餐。
 * <p>比管理端 RoomVO 多 setMeals；实时房态与时间轴由 transaction 的 room-realtime 提供。
 */
@Getter
@Setter
public class BrowseRoomVO {

    private Long id;
    private Long storeId;
    private Long roomTypeId;
    private String name;
    private Integer capacity;       // room_type.max_capacity
    private String status;
    private String roomTypeName;
    private Integer minCapacity;
    private Integer maxCapacity;
    private List<SetMealVO> setMeals;
}
