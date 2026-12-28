package com.ktv.store.store;

import com.ktv.common.result.PageResult;
import com.ktv.store.store.dto.StoreQueryDTO;
import com.ktv.store.store.entity.StoreDO;
import com.ktv.store.store.mapper.StoreMapper;
import com.ktv.store.store.service.StoreService;
import com.ktv.store.store.vo.StoreVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 门店省份精确筛选（真实 MySQL，不替代为 H2）。
 * 测试数据统一 M5BE03 前缀，前后各物理清理一次，不污染演示数据。
 */
@SpringBootTest
class StoreProvinceFilterTest {

    private static final String MARK = "M5BE03";

    @Autowired
    private StoreService storeService;

    @Autowired
    private StoreMapper storeMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanUp();
        insert("P1", "M5BE03-江西省", "M5BE03-南昌市", "M5BE03-东湖区", "M5BE03-addr-P1", "OPEN");
        insert("P2", "M5BE03-江西省", "M5BE03-南昌市", "M5BE03-西湖区", "M5BE03-addr-P2", "CLOSED");
        insert("P3", "M5BE03-江西省", "M5BE03-赣州市", "M5BE03-章贡区", "M5BE03-addr-P3", "OPEN");
        insert("P4", "M5BE03-浙江省", "M5BE03-杭州市", "M5BE03-西湖区", "M5BE03-addr-P4", "OPEN");
        insert("P5", "M5BE03-江西省", "M5BE03-南昌市", "M5BE03-东湖区", "M5BE03-addr-P5", "OPEN");
        jdbcTemplate.update("UPDATE store SET deleted = 1 WHERE name = ?", MARK + "-P5");
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    void provinceShouldMatchExactlyAndCombineWithOtherFilters() {
        PageResult<StoreVO> exact = query(dto(q -> q.setProvince("M5BE03-江西省")));
        assertEquals(3, exact.getTotal(), "province 必须精确匹配，已逻辑删除的 P5 不计入");
        assertEquals(Set.of(MARK + "-P1", MARK + "-P2", MARK + "-P3"), names(exact));

        PageResult<StoreVO> substring = query(dto(q -> q.setProvince("M5BE03-江西")));
        assertEquals(0, substring.getTotal(), "province 传子串不能误命中");

        PageResult<StoreVO> open = query(dto(q -> {
            q.setProvince("M5BE03-江西省");
            q.setStatus("OPEN");
        }));
        assertEquals(2, open.getTotal());
        assertEquals(Set.of(MARK + "-P1", MARK + "-P3"), names(open));

        PageResult<StoreVO> combined = query(dto(q -> {
            q.setProvince("M5BE03-江西省");
            q.setCity("M5BE03-南昌市");
            q.setDistrict("M5BE03-西湖区");
            q.setStatus("CLOSED");
            q.setKeyword("M5BE03-addr-P2");
        }));
        assertEquals(1, combined.getTotal(), "province 与 city/district/keyword/status 必须全部 AND");
        assertEquals(Set.of(MARK + "-P2"), names(combined));

        PageResult<StoreVO> keywordInProvince = query(dto(q -> {
            q.setProvince("M5BE03-江西省");
            q.setKeyword("M5BE03-addr-P3");
        }));
        assertEquals(1, keywordInProvince.getTotal(), "keyword OR 组仍需被括号包住，与 province 为 AND");
        assertEquals(Set.of(MARK + "-P3"), names(keywordInProvince));

        PageResult<StoreVO> keywordOtherProvince = query(dto(q -> {
            q.setProvince("M5BE03-浙江省");
            q.setKeyword("M5BE03-addr-P3");
        }));
        assertEquals(0, keywordOtherProvince.getTotal(), "keyword 命中但省份不匹配时不得返回");

        PageResult<StoreVO> blankProvince = query(dto(q -> {
            q.setProvince("   ");
            q.setKeyword(MARK);
        }));
        assertEquals(4, blankProvince.getTotal(), "空白 province 不参与筛选，与不传结果一致");

        PageResult<StoreVO> withoutProvince = query(dto(q -> q.setKeyword(MARK)));
        assertEquals(4, withoutProvince.getTotal());
        assertEquals(names(blankProvince), names(withoutProvince));
    }

    private void insert(String name, String province, String city, String district, String address, String status) {
        StoreDO store = new StoreDO();
        store.setName(MARK + "-" + name);
        store.setProvince(province);
        store.setCity(city);
        store.setDistrict(district);
        store.setAddress(address);
        store.setLongitude(new BigDecimal("120.1000000"));
        store.setLatitude(new BigDecimal("30.1000000"));
        store.setBusinessStatus(status);
        store.setContactNumber("0571-00000000");
        store.setOpenTime(LocalTime.of(10, 0));
        store.setCloseTime(LocalTime.of(2, 0));
        store.setIsArchive(0);
        assertEquals(1, storeMapper.insert(store));
    }

    private void cleanUp() {
        jdbcTemplate.update("DELETE FROM store WHERE name LIKE ?", MARK + "%");
    }

    private PageResult<StoreVO> query(StoreQueryDTO queryDTO) {
        return storeService.pageQueryStore(queryDTO);
    }

    private StoreQueryDTO dto(java.util.function.Consumer<StoreQueryDTO> customizer) {
        StoreQueryDTO dto = new StoreQueryDTO();
        dto.setPage(1);
        dto.setSize(500);
        customizer.accept(dto);
        return dto;
    }

    private Set<String> names(PageResult<StoreVO> result) {
        List<StoreVO> records = result.getRecords();
        return records.stream().map(StoreVO::getName).collect(Collectors.toSet());
    }
}
