-- V1__create_store_tables.sql
-- 库：ktv_store_db（store-service 专属）。MySQL 8 / InnoDB / utf8mb4。
-- id 由应用雪花生成（MP ASSIGN_ID），非自增。
-- 约定：created_at/updated_at 每表必备；deleted 逻辑删除；不建物理外键（逻辑关联+索引）；
--       金额整数分 BIGINT；时间 24 小时 TIME；枚举存字符串；经纬度 DECIMAL(10,7)。

-- M5-02 容器初始化：允许被 docker-entrypoint-initdb.d 直接从空库执行
CREATE DATABASE IF NOT EXISTS ktv_store_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE ktv_store_db;

CREATE TABLE `store` (
  `id` BIGINT NOT NULL COMMENT '门店ID(雪花)',
  `name` VARCHAR(64) NOT NULL COMMENT '门店名(区分同城同品牌，如 示例广场店)',
  `province` VARCHAR(32) NOT NULL,
  `city` VARCHAR(32) NOT NULL,
  `district` VARCHAR(32) NOT NULL,
  `address` VARCHAR(255) NOT NULL,
  `longitude` DECIMAL(10,7) NOT NULL,
  `latitude` DECIMAL(10,7) NOT NULL,
  `business_status` VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
  `contact_number` VARCHAR(20) NOT NULL,
  `open_time` TIME NOT NULL COMMENT '开门时间',
  `close_time` TIME NOT NULL COMMENT '关门时间；close_time<open_time 表示营业至次日',
  `is_archive` TINYINT NOT NULL DEFAULT 0 COMMENT '1=退盟归档，永久不营业',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 1=删',
  PRIMARY KEY (`id`),
  KEY `idx_region` (`province`,`city`,`district`),
  KEY `idx_business_status` (`business_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='门店';

CREATE TABLE `room_type` (
  `id` BIGINT NOT NULL,
  `name` VARCHAR(32) NOT NULL COMMENT '小包/中包/大包/VIP',
  `min_capacity` INT NOT NULL,
  `max_capacity` INT NOT NULL,
  `remark` VARCHAR(255) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='包厢类型(全局)';

CREATE TABLE `room` (
  `id` BIGINT NOT NULL,
  `store_id` BIGINT NOT NULL COMMENT '逻辑关联 store.id',
  `name` VARCHAR(32) NOT NULL COMMENT '如 V01',
  `room_type_id` BIGINT NOT NULL COMMENT '逻辑关联 room_type.id',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED/MAINTENANCE',
  `remark` VARCHAR(255) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_store_type` (`store_id`,`room_type_id`),
  KEY `idx_store_status` (`store_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='包厢';

CREATE TABLE `set_meal` (
  `id` BIGINT NOT NULL,
  `name` VARCHAR(64) NOT NULL COMMENT '如 3小时套餐',
  `duration_minutes` INT NOT NULL COMMENT '套餐时长(分钟)',
  `price` BIGINT NOT NULL COMMENT '价格(整数分)',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ON_SALE' COMMENT 'ON_SALE/OFF_SALE',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='套餐(全局)';

-- 映射表：套餐↔包厢类型 多对多。
-- 例外：用物理删（映射关系重加会撞唯一键）；若改逻辑删，需把 deleted 并入唯一键。
CREATE TABLE `set_meal_room_type` (
  `set_meal_id` BIGINT NOT NULL,
  `room_type_id` BIGINT NOT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`set_meal_id`,`room_type_id`),
  KEY `idx_room_type` (`room_type_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='套餐-包厢类型关联';