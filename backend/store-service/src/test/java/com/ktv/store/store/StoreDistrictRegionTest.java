package com.ktv.store.store;

import com.ktv.common.result.PageResult;
import com.ktv.store.store.dto.StoreQueryDTO;
import com.ktv.store.store.entity.StoreDO;
import com.ktv.store.store.mapper.StoreMapper;
import com.ktv.store.store.service.StoreService;
import com.ktv.store.store.vo.StoreRegionVO;
import com.ktv.store.store.vo.StoreVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 门店区县精确筛选与省市区聚合（真实 MySQL，不替代为 H2）。
 * 测试数据统一 M5BE02 前缀，前后各物理清理一次，不污染演示数据。
 */
@SpringBootTest
class StoreDistrictRegionTest {

    private static final String MARK = "M5BE02";

    @Autowired
    private StoreService storeService;

    @Autowired
    private StoreMapper storeMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanUp();
        insert("A1", "M5BE02-省A", "M5BE02-市A", "M5BE02-区A", "M5BE02-addr-A1", "OPEN");
        insert("A1Dup", "M5BE02-省A", "M5BE02-市A", "M5BE02-区A", "M5BE02-addr-A1Dup", "OPEN");
        insert("A2", "M5BE02-省A", "M5BE02-市A", "M5BE02-区A2", "M5BE02-addr-A2", "CLOSED");
        insert("B1", "M5BE02-省A", "M5BE02-市B", "M5BE02-区B", "M5BE02-addr-B1", "OPEN");
        insert("C1", "M5BE02-省C", "M5BE02-市C", "M5BE02-区C", "M5BE02-addr-C1", "OPEN");
        insert("D1", "M5BE02-省D", "M5BE02-市D", "M5BE02-区D", "M5BE02-addr-D1", "OPEN");
        jdbcTemplate.update("UPDATE store SET deleted = 1 WHERE name = ?", MARK + "-D1");
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    void districtShouldMatchExactlyAndCombineWithOtherFilters() {
        PageResult<StoreVO> exact = query(dto(q -> q.setDistrict("M5BE02-区A")));
        assertEquals(2, exact.getTotal(), "district 必须精确匹配，不能把 区A2 一起查出来");
        assertEquals(Set.of(MARK + "-A1", MARK + "-A1Dup"), names(exact));

        PageResult<StoreVO> closed = query(dto(q -> {
            q.setDistrict("M5BE02-区A2");
            q.setStatus("CLOSED");
        }));
        assertEquals(1, closed.getTotal());
        assertEquals(Set.of(MARK + "-A2"), names(closed));

        PageResult<StoreVO> combined = query(dto(q -> {
            q.setDistrict("M5BE02-区A");
            q.setCity("M5BE02-市A");
            q.setKeyword("M5BE02-addr-A1Dup");
            q.setStatus("OPEN");
        }));
        assertEquals(1, combined.getTotal(), "district 与 city/keyword/status 必须 AND");
        assertEquals(Set.of(MARK + "-A1Dup"), names(combined));

        PageResult<StoreVO> blankDistrict = query(dto(q -> {
            q.setDistrict("   ");
            q.setKeyword(MARK);
        }));
        assertEquals(5, blankDistrict.getTotal(), "空白 district 不参与筛选，已逻辑删除的 D1 不计入");

        PageResult<StoreVO> cityStillFuzzy = query(dto(q -> q.setCity("市A")));
        assertEquals(3, cityStillFuzzy.getTotal(), "city 保持模糊匹配");
        assertEquals(Set.of(MARK + "-A1", MARK + "-A1Dup", MARK + "-A2"), names(cityStillFuzzy));
    }

    @Test
    void regionsShouldDedupeSortAndFilterByStatus() {
        List<StoreRegionVO> all = storeService.listStoreRegions(null);
        assertNotNull(all);
        List<String> allKeys = keys(all);
        assertEquals(allKeys.size(), allKeys.stream().distinct().count(), "regions 不得有重复");
        assertEquals(sorted(all), all, "regions 应按省/市/区升序");

        List<String> testRegions = keys(all.stream()
                .filter(r -> r.getProvince() != null && r.getProvince().startsWith(MARK + "-"))
                .toList());
        assertEquals(List.of(
                "M5BE02-省A|M5BE02-市A|M5BE02-区A",
                "M5BE02-省A|M5BE02-市A|M5BE02-区A2",
                "M5BE02-省A|M5BE02-市B|M5BE02-区B",
                "M5BE02-省C|M5BE02-市C|M5BE02-区C"
        ), testRegions, "同区县多店只保留一条；已逻辑删除的 D1 不出现");

        List<String> open = testRegionKeys(storeService.listStoreRegions("OPEN"));
        assertEquals(List.of(
                "M5BE02-省A|M5BE02-市A|M5BE02-区A",
                "M5BE02-省A|M5BE02-市B|M5BE02-区B",
                "M5BE02-省C|M5BE02-市C|M5BE02-区C"
        ), open, "status=OPEN 过滤生效");

        List<String> closed = testRegionKeys(storeService.listStoreRegions("CLOSED"));
        assertEquals(List.of("M5BE02-省A|M5BE02-市A|M5BE02-区A2"), closed);

        List<String> blank = testRegionKeys(storeService.listStoreRegions("   "));
        assertEquals(testRegions, blank, "空白 status 视为不传");

        List<StoreRegionVO> empty = storeService.listStoreRegions("NO_SUCH_STATUS");
        assertNotNull(empty);
        assertTrue(empty.isEmpty(), "无匹配门店时返回空数组");
    }

    private List<String> testRegionKeys(List<StoreRegionVO> regions) {
        return keys(regions.stream()
                .filter(r -> r.getProvince() != null && r.getProvince().startsWith(MARK + "-"))
                .toList());
    }

    private List<StoreRegionVO> sorted(List<StoreRegionVO> regions) {
        return regions.stream()
                .sorted(Comparator.comparing(StoreRegionVO::getProvince)
                        .thenComparing(StoreRegionVO::getCity)
                        .thenComparing(StoreRegionVO::getDistrict))
                .toList();
    }

    private List<String> keys(List<StoreRegionVO> regions) {
        return regions.stream()
                .map(r -> r.getProvince() + "|" + r.getCity() + "|" + r.getDistrict())
                .toList();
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
