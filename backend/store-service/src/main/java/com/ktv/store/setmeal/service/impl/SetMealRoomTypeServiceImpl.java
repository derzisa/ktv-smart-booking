package com.ktv.store.setmeal.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ktv.store.setmeal.entity.SetMealRoomTypeDO;
import com.ktv.store.setmeal.mapper.SetMealRoomTypeMapper;
import com.ktv.store.setmeal.service.SetMealRoomTypeService;
import org.springframework.stereotype.Service;

@Service
public class SetMealRoomTypeServiceImpl
        extends ServiceImpl<SetMealRoomTypeMapper, SetMealRoomTypeDO>
        implements SetMealRoomTypeService {
}