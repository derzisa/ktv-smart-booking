package com.ktv.store;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan({
        "com.ktv.store.store.mapper",
        "com.ktv.store.room.mapper",
        "com.ktv.store.roomtype.mapper",
        "com.ktv.store.setmeal.mapper"
})
public class StoreServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(StoreServiceApplication.class, args);
    }
}