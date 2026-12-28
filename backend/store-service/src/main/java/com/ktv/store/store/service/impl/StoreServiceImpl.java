package com.ktv.store.store.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.store.store.dto.StoreQueryDTO;
import com.ktv.store.store.dto.StoreSaveDTO;
import com.ktv.store.store.dto.StoreUpdateDTO;
import com.ktv.store.store.entity.StoreDO;
import com.ktv.store.store.mapper.StoreMapper;
import com.ktv.store.store.service.StoreService;
import com.ktv.store.store.vo.StoreRegionVO;
import com.ktv.store.store.vo.StoreVO;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
public class StoreServiceImpl extends ServiceImpl<StoreMapper, StoreDO> implements StoreService {

    @Override
    public PageResult<StoreVO> pageQueryStore(StoreQueryDTO queryDTO) {


        //1、创建分页对象
        Page<StoreDO> page = new Page<>(queryDTO.getPage(), queryDTO.getSize());

        //2、创建查询包装器
        LambdaQueryWrapper<StoreDO> queryWrapper = new LambdaQueryWrapper<>();
        String keyword = queryDTO.getKeyword();
        queryWrapper
                .eq(StringUtils.hasText(queryDTO.getProvince()), StoreDO::getProvince, queryDTO.getProvince())
                .like(StringUtils.hasText(queryDTO.getCity()), StoreDO::getCity, queryDTO.getCity())
                .eq(StringUtils.hasText(queryDTO.getDistrict()), StoreDO::getDistrict, queryDTO.getDistrict())
                .like(StringUtils.hasText(queryDTO.getName()), StoreDO::getName, queryDTO.getName())
                .like(StringUtils.hasText(queryDTO.getAddress()), StoreDO::getAddress, queryDTO.getAddress())
                .eq(StringUtils.hasText(queryDTO.getStatus()), StoreDO::getBusinessStatus, queryDTO.getStatus())
                // keyword 条件必须整组加括号（city LIKE ? OR name LIKE ? OR address LIKE ?），
                // 避免 OR 逃出吞掉 city/name/address/status
                .and(StringUtils.hasText(keyword), w -> w
                        .like(StoreDO::getCity, keyword)
                        .or()
                        .like(StoreDO::getName, keyword)
                        .or()
                        .like(StoreDO::getAddress, keyword));

        //3、开始分页查询
        Page<StoreDO> storeDOPage = page(page, queryWrapper);

        //4、转换成VO
        List<StoreVO> vos = storeDOPage.getRecords().stream().map(d -> {
            StoreVO v = new StoreVO();
            BeanUtils.copyProperties(d, v);
            v.setStatus(d.getBusinessStatus());   // 跨名手动
            return v;
        }).toList();
        //5、返回vo
        return new PageResult<>(vos, storeDOPage.getTotal(), queryDTO.getPage(), queryDTO.getSize());
    }

    @Override
    public List<StoreRegionVO> listStoreRegions(String status) {
        LambdaQueryWrapper<StoreDO> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper
                .select(StoreDO::getProvince, StoreDO::getCity, StoreDO::getDistrict)
                .eq(StringUtils.hasText(status), StoreDO::getBusinessStatus, status)
                .groupBy(StoreDO::getProvince, StoreDO::getCity, StoreDO::getDistrict)
                .orderByAsc(StoreDO::getProvince, StoreDO::getCity, StoreDO::getDistrict);

        return list(queryWrapper).stream().map(d -> {
            StoreRegionVO v = new StoreRegionVO();
            BeanUtils.copyProperties(d, v);
            return v;
        }).toList();
    }

    @Override
    public void addStore(StoreSaveDTO saveDTO) {
        StoreDO storeDO = new StoreDO();
        BeanUtils.copyProperties(saveDTO, storeDO);
        boolean saved = save(storeDO);
        if (!saved)
            throw new BizException(ResultCode.SYSTEM_ERROR, "添加门店失败");
    }

    @Override
    public void deleteStoreById(Long id) {
        boolean removed = removeById(id);
        if (!removed)
            throw new BizException(ResultCode.NOT_FOUND, "删除门店失败");
    }

    @Override
    public void updateStoreById(Long id, StoreUpdateDTO dto) {
        if (getById(id) == null)
            throw new BizException(ResultCode.NOT_FOUND); // 不存在
        StoreDO storeDO = new StoreDO();
        BeanUtils.copyProperties(dto, storeDO);   // 同名字段拷（businessStatus 两边同名，直接拷）
        storeDO.setId(id);                        // id 用路径的
        boolean updated = updateById(storeDO);// 按 id 更新（null 字段默认不更新）
        if (!updated)
            throw new BizException(ResultCode.SYSTEM_ERROR, "修改门店失败");
    }

    @Override
    public StoreVO getStoreById(Long id) {
        StoreDO storeDO = getById(id);
        if (storeDO == null) {
            throw new BizException(ResultCode.NOT_FOUND, "门店不存在");
        } else {
            StoreVO storeVO = new StoreVO();
            BeanUtils.copyProperties(storeDO, storeVO);
            storeVO.setStatus(storeDO.getBusinessStatus());
            return storeVO;
        }
    }


}
