-- V2__create_user_tables.sql
-- 库：ktv_user_db（user-service 专属）。MySQL 8 / InnoDB / utf8mb4。
-- id 由应用雪花生成（MP ASSIGN_ID），非自增。
-- 约定同 V1：created_at/updated_at 必备；deleted 逻辑删除；不建物理外键；
--            枚举存字符串；密码只存 BCrypt 哈希（60 位，留 100 余量）。

-- M5-02 容器初始化：允许被 docker-entrypoint-initdb.d 直接从空库执行
CREATE DATABASE IF NOT EXISTS ktv_user_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE ktv_user_db;

CREATE TABLE `customer_account` (
  `id` BIGINT NOT NULL COMMENT '顾客账号ID(雪花)',
  `phone` VARCHAR(20) NOT NULL COMMENT '登录手机号(唯一)',
  `password` VARCHAR(100) NOT NULL COMMENT 'BCrypt 哈希，禁止明文/MD5',
  `nickname` VARCHAR(32) DEFAULT NULL COMMENT '昵称，空则前端展示“用户+手机尾号”',
  `avatar_url` VARCHAR(255) DEFAULT NULL,
  `wechat_openid` VARCHAR(64) DEFAULT NULL COMMENT '预留：微信公众号网页授权 openid，phase1 不写入',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED（门店员工可封锁）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 1=删',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_phone` (`phone`),
  UNIQUE KEY `uk_wechat_openid` (`wechat_openid`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='顾客账号';

CREATE TABLE `staff_account` (
  `id` BIGINT NOT NULL COMMENT '员工账号ID(雪花)',
  `phone` VARCHAR(20) NOT NULL COMMENT '登录手机号(唯一)',
  `password` VARCHAR(100) NOT NULL COMMENT 'BCrypt 哈希',
  `name` VARCHAR(32) NOT NULL COMMENT '真实姓名',
  `role` TINYINT NOT NULL COMMENT '1=总部(store_id 必须为 NULL) 2=门店(store_id 必须有值)',
  `store_id` BIGINT DEFAULT NULL COMMENT '逻辑关联 store.id，仅 role=2 使用',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED（离职/退盟后禁用）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 1=删',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_phone` (`phone`),
  KEY `idx_store_id` (`store_id`),
  CONSTRAINT `chk_staff_role_store` CHECK (
    (`role` = 1 AND `store_id` IS NULL) OR (`role` = 2 AND `store_id` IS NOT NULL)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='员工账号';

-- 初始管理员（总部，role=1）：
-- password 必须换成 BCrypt 哈希，先生成再插入，不要手抄网上的哈希：
--   INSERT INTO `staff_account` (id, phone, password, name, role, store_id)
--   VALUES (1, '18800000000', '<BCRYPT_HASH_OF_admin123>', '超级管理员', 1, NULL);
