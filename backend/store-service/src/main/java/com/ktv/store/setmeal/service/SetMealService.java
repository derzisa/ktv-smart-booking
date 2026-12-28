package com.ktv.store.setmeal.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.ktv.store.setmeal.dto.SetMealQueryDTO;
import com.ktv.store.setmeal.dto.SetMealSaveDTO;
import com.ktv.store.setmeal.dto.SetMealUpdateDTO;
import com.ktv.store.setmeal.entity.SetMealDO;
import com.ktv.store.setmeal.vo.SetMealVO;

import java.util.List;

public interface SetMealService extends IService<SetMealDO> {

    List<SetMealVO> listSetMeal(SetMealQueryDTO queryDTO);

    void addSetMeal(SetMealSaveDTO saveDTO);

    void deleteSetMealById(Long id);

    void updateSetMealById(Long id, SetMealUpdateDTO updateDTO);

    SetMealVO getSetMealById(Long id);
}