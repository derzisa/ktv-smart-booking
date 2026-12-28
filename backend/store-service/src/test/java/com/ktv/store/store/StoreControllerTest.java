package com.ktv.store.store;

import com.ktv.common.result.PageResult;
import com.ktv.store.store.controller.StoreController;
import com.ktv.store.store.service.StoreService;
import com.ktv.store.store.vo.StoreRegionVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 门店接口路由与参数绑定测试：静态 /regions 不得被 /{id} 吞掉 */
class StoreControllerTest {

    private StoreService storeService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        storeService = mock(StoreService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new StoreController(storeService)).build();
    }

    @Test
    void listRegionsShouldMapStaticPathAndPassStatus() throws Exception {
        StoreRegionVO region = new StoreRegionVO();
        region.setProvince("测试省");
        region.setCity("测试市");
        region.setDistrict("测试区");
        when(storeService.listStoreRegions("OPEN")).thenReturn(List.of(region));

        mockMvc.perform(get("/api/stores/regions").param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].province").value("测试省"))
                .andExpect(jsonPath("$.data[0].city").value("测试市"))
                .andExpect(jsonPath("$.data[0].district").value("测试区"));

        verify(storeService).listStoreRegions("OPEN");
    }

    @Test
    void listRegionsWithoutStatusShouldPassNull() throws Exception {
        when(storeService.listStoreRegions(isNull())).thenReturn(List.of());

        mockMvc.perform(get("/api/stores/regions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());

        verify(storeService).listStoreRegions(isNull());
    }

    @Test
    void listStoresShouldBindDistrictQueryParam() throws Exception {
        when(storeService.pageQueryStore(any())).thenReturn(new PageResult<>(List.of(), 0, 1, 10));

        mockMvc.perform(get("/api/stores").param("district", "测试区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(storeService).pageQueryStore(argThat(dto -> "测试区".equals(dto.getDistrict())));
    }
}
