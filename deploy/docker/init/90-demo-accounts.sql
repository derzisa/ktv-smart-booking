-- M5-02 演示账号种子（仅本地 Compose 演示用，不属于 V1–V4 契约）
-- 密码均为 BCrypt 哈希（cost 10），明文只写在 deploy/docker/README.md 的「演示账号」一节。
-- 幂等：INSERT IGNORE，固定主键。
--
-- 账号：
--   总部管理员  18800000000 / Admin@12345      role=1
--   门店员工    18800000002 / Store@12345      role=2，门店=演示·西湖文化广场店
--   演示顾客    18800000001 / Customer@12345

CREATE DATABASE IF NOT EXISTS ktv_user_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE ktv_user_db;

INSERT IGNORE INTO staff_account (id, phone, password, name, role, store_id, status) VALUES
  (1, '18800000000', '$2a$10$nxGEOYvKu0ZSwXnDPSAcG.El/qSS5BZ8u9WfZHqcjr7FGpE1UXUwm', '超级管理员', 1, NULL, 'ACTIVE'),
  (2, '18800000002', '$2a$10$tJecVxjQRlZbQZjg9Ui3muMyKluHqIRohC9KwdyfdKHRdwNV2sNTa', '演示门店员工', 2, 800000000000000001, 'ACTIVE');

INSERT IGNORE INTO customer_account (id, phone, password, nickname, status) VALUES
  (800000000000000101, '18800000001', '$2a$10$cv9IS4pLVB7Qxc/8PLnrYOZ9OaSbh5fT3amEnYCAvqkpSdH1d6IlW', '演示顾客', 'ACTIVE');
