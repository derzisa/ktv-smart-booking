package com.ktv.store.store.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.ktv.common.result.PageResult;
import com.ktv.store.store.dto.StoreQueryDTO;
import com.ktv.store.store.dto.StoreSaveDTO;
import com.ktv.store.store.dto.StoreUpdateDTO;
import com.ktv.store.store.entity.StoreDO;
import com.ktv.store.store.vo.StoreRegionVO;
import com.ktv.store.store.vo.StoreVO;

import java.util.List;

public interface StoreService extends IService<StoreDO> {
    //分页查询门店
    PageResult<StoreVO> pageQueryStore(StoreQueryDTO queryDTO);

    //查询门店省市区去重列表
    List<StoreRegionVO> listStoreRegions(String status);

    //新增门店
    void addStore(StoreSaveDTO saveDTO);

    //根据id删除门店
    void deleteStoreById(Long id);

    //根据id修改门店
    void updateStoreById(Long id, StoreUpdateDTO saveDTO);


    StoreVO getStoreById(Long id);
}
