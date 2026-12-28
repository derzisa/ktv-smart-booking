package com.ktv.store;

import com.ktv.store.store.mapper.PingMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
public class MpPingTest {
    @Autowired
    PingMapper pingMapper;

    @Test
    public void ping() {
        assertEquals(1, ((Number) pingMapper.ping()).intValue());
    }
}