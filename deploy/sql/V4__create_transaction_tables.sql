-- V4__create_transaction_tables.sql
-- 库：ktv_transaction_db（transaction-service 专属）。MySQL 8 / InnoDB / utf8mb4。
-- 状态：已执行到 ktv_transaction_db；后续变更只增不改。
-- 约定：id 由应用雪花生成；created_at/updated_at/deleted 每表必备；不建物理外键；
--       金额整数分 BIGINT；时间 DATETIME(0) 本地时间；枚举存字符串；预约区间左闭右开。

-- M5-02 容器初始化：允许被 docker-entrypoint-initdb.d 直接从空库执行
CREATE DATABASE IF NOT EXISTS ktv_transaction_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE ktv_transaction_db;

CREATE TABLE `booking` (
  `id` BIGINT NOT NULL COMMENT '预约ID(雪花)',
  `booking_no` VARCHAR(32) NOT NULL COMMENT '业务编号 BKyyyyMMddxxxxxx',
  `customer_id` BIGINT NOT NULL COMMENT '逻辑关联 customer_account.id',
  `store_id` BIGINT NOT NULL COMMENT '逻辑关联 store.id',
  `store_name` VARCHAR(64) NOT NULL COMMENT '门店名快照',
  `room_id` BIGINT NOT NULL COMMENT '逻辑关联 room.id',
  `room_name` VARCHAR(32) NOT NULL COMMENT '包厢名快照',
  `room_type_id` BIGINT NOT NULL COMMENT '逻辑关联 room_type.id',
  `room_type_name` VARCHAR(32) NOT NULL COMMENT '包厢类型名快照',
  `set_meal_id` BIGINT NOT NULL COMMENT '逻辑关联 set_meal.id',
  `set_meal_name` VARCHAR(64) NOT NULL COMMENT '套餐名快照',
  `package_price` BIGINT NOT NULL COMMENT '套餐单价快照(整数分)',
  `duration_minutes` INT NOT NULL COMMENT '套餐时长快照(分钟)',
  `start_time` DATETIME NOT NULL COMMENT '预约开始(分钟精度)',
  `end_time` DATETIME NOT NULL COMMENT '预约结束(分钟精度)',
  `booking_status` VARCHAR(24) NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT 'PENDING_PAYMENT/CONFIRMED/IN_USE/COMPLETED/CANCELLED/EXPIRED',
  `expires_at` DATETIME DEFAULT NULL COMMENT '待支付截止时间；支付成功后清空',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 1=删',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_booking_no` (`booking_no`),
  KEY `idx_room_interval` (`room_id`,`start_time`,`end_time`),
  KEY `idx_room_status_interval` (`room_id`,`booking_status`,`start_time`,`end_time`),
  KEY `idx_customer_created` (`customer_id`,`created_at`),
  KEY `idx_status_expires` (`booking_status`,`expires_at`),
  KEY `idx_status_start` (`booking_status`,`start_time`),
  CONSTRAINT `chk_booking_time` CHECK (`end_time` > `start_time`),
  CONSTRAINT `chk_booking_duration` CHECK (`duration_minutes` > 0),
  CONSTRAINT `chk_booking_price` CHECK (`package_price` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预约主表';

CREATE TABLE `orders` (
  `id` BIGINT NOT NULL COMMENT '订单ID(雪花)',
  `order_no` VARCHAR(32) NOT NULL COMMENT '业务编号 ORyyyyMMddxxxxxx',
  `booking_id` BIGINT NOT NULL COMMENT '逻辑关联 booking.id；phase1 一会一单',
  `customer_id` BIGINT NOT NULL COMMENT '逻辑关联 customer_account.id',
  `total_amount` BIGINT NOT NULL COMMENT '订单原价(整数分)',
  `payable_amount` BIGINT NOT NULL COMMENT '应付金额(整数分)',
  `paid_amount` BIGINT NOT NULL DEFAULT 0 COMMENT '已支付金额(整数分)',
  `payment_status` VARCHAR(24) NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT 'PENDING_PAYMENT/PAID/CLOSED/REFUNDED(预留)',
  `payment_channel` VARCHAR(24) NOT NULL DEFAULT 'PLATFORM_MOCK' COMMENT 'phase1 仅模拟支付',
  `expires_at` DATETIME NOT NULL COMMENT '订单支付截止时间',
  `paid_at` DATETIME DEFAULT NULL COMMENT '模拟支付成功时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 1=删',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  UNIQUE KEY `uk_booking_id` (`booking_id`),
  KEY `idx_customer_created` (`customer_id`,`created_at`),
  KEY `idx_payment_expires` (`payment_status`,`expires_at`),
  CONSTRAINT `chk_order_amount` CHECK (`total_amount` >= 0 AND `payable_amount` >= 0 AND `paid_amount` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单表(与预约状态分离)';

CREATE TABLE `room_booking_guard` (
  `room_id` BIGINT NOT NULL COMMENT '包厢ID；每个包厢一条稳定记录',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 1=删',
  PRIMARY KEY (`room_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='包厢占用行锁';

CREATE TABLE `device_event` (
  `id` BIGINT NOT NULL COMMENT '事件ID(雪花)',
  `booking_id` BIGINT NOT NULL COMMENT '逻辑关联 booking.id',
  `room_id` BIGINT NOT NULL COMMENT '逻辑关联 room.id',
  `event_type` VARCHAR(24) NOT NULL COMMENT 'OPEN_DOOR',
  `event_status` VARCHAR(16) NOT NULL COMMENT 'SUCCESS/FAILED',
  `idempotency_key` VARCHAR(64) NOT NULL COMMENT '调度内部幂等键（非客户端 API 幂等）',
  `occurred_at` DATETIME NOT NULL COMMENT '事件发生时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 1=删',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_idempotency` (`idempotency_key`),
  UNIQUE KEY `uk_booking_event` (`booking_id`,`event_type`),
  KEY `idx_room_occurred` (`room_id`,`occurred_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模拟开门事件';
