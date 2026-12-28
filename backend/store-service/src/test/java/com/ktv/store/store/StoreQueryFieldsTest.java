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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GET /api/stores 查询条件测试（真实 MySQL，不替代为 H2）。
 * 测试数据统一使用 M5BE01 前缀，前后各物理清理一次，不污染演示数据。
 */
@SpringBootTest
class StoreQueryFieldsTest {

    private static final String MARK = "M5BE01";

    @Autowired
    private StoreService storeService;

    @Autowired
    private StoreMapper storeMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        cleanUp();
        insert("M5BE01-name-K", "M5BE01-city-A", "M5BE01-addr-A", "OPEN");
        insert("M5BE01-name-A", "M5BE01-city-A", "M5BE01-addr-B", "CLOSED");
        insert("M5BE01-name-C", "M5BE01-city-C", "M5BE01-addr-C", "OPEN");
        insert("M5BE01-name-D", "M5BE01-city-D", "M5BE01-addr-D", "CLOSED");
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    void keywordShouldHitCity() {
        PageResult<StoreVO> result = query(dto(q -> q.setKeyword("M5BE01-city-A")));

        assertEquals(2, result.getTotal(), "keyword 命中城市应有 2 条");
        assertEquals(Set.of("M5BE01-name-K", "M5BE01-name-A"), names(result));
    }

    @Test
    void keywordShouldHitName() {
        PageResult<StoreVO> result = query(dto(q -> q.setKeyword("M5BE01-name-K")));

        assertEquals(1, result.getTotal());
        assertEquals(Set.of("M5BE01-name-K"), names(result));
    }

    @Test
    void keywordShouldHitAddress() {
        PageResult<StoreVO> result = query(dto(q -> q.setKeyword("M5BE01-addr-C")));

        assertEquals(1, result.getTotal());
        assertEquals(Set.of("M5BE01-name-C"), names(result));
    }

    @Test
    void keywordOrGroupShouldNotSwallowStatus() {
        PageResult<StoreVO> result = query(dto(q -> {
            q.setKeyword("M5BE01-city-A");
            q.setStatus("OPEN");
        }));

        assertEquals(1, result.getTotal(), "keyword OR 组必须被括号包住，status 仍生效");
        assertEquals(Set.of("M5BE01-name-K"), names(result));
    }

    @Test
    void keywordWithStatusShouldCombineAsAnd() {
        PageResult<StoreVO> result = query(dto(q -> {
            q.setKeyword(MARK);
            q.setStatus("OPEN");
        }));

        assertEquals(2, result.getTotal(), "keyword 与 status 必须 AND，命中 OPEN 的两条");
        assertEquals(Set.of("M5BE01-name-K", "M5BE01-name-C"), names(result));
    }

    @Test
    void independentFieldsShouldCombineWithAnd() {
        PageResult<StoreVO> hit = query(dto(q -> {
            q.setCity("M5BE01-city-A");
            q.setName("M5BE01-name-K");
            q.setAddress("M5BE01-addr-A");
            q.setStatus("OPEN");
        }));
        assertEquals(1, hit.getTotal(), "city/name/address/status 之间必须是 AND");
        assertEquals(Set.of("M5BE01-name-K"), names(hit));

        PageResult<StoreVO> miss = query(dto(q -> {
            q.setCity("M5BE01-city-A");
            q.setName("M5BE01-name-A");
            q.setAddress("M5BE01-addr-A");
        }));
        assertEquals(0, miss.getTotal(), "任一独立条件不匹配即不返回");
    }

    @Test
    void blankParamsShouldBeIgnoredAndTotalCorrect() {
        PageResult<StoreVO> result = query(dto(q -> {
            q.setCity("  ");
            q.setName("");
            q.setAddress("");
            q.setStatus("");
            q.setKeyword("   ");
        }));

        assertTrue(result.getTotal() >= 4, "空白参数不应参与条件");
        assertTrue(names(result).containsAll(Set.of(
                "M5BE01-name-K", "M5BE01-name-A", "M5BE01-name-C", "M5BE01-name-D")));

        PageResult<StoreVO> all = query(dto(q -> q.setKeyword(MARK)));
        assertEquals(4, all.getTotal(), "分页 total 应等于命中条数");
        assertEquals(4, all.getRecords().size());
    }

    private void insert(String name, String city, String address, String status) {
        StoreDO store = new StoreDO();
        store.setName(name);
        store.setProvince("测试省");
        store.setCity(city);
        store.setDistrict("测试区");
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
