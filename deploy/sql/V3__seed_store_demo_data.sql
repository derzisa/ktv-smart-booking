-- V3__seed_store_demo_data.sql
-- 演示数据（本地/演示环境）：全局包厢类型 3 种、每门店 3 个包厢、全局套餐 3 个。
-- 幂等：类型/套餐/关联按固定主键 IGNORE；包厢按 (store_id,name) 判重，id 用 UUID_SHORT()。
-- 注意：room_type / set_meal 为全局（无 store_id）；门店通过 room.store_id 关联。

-- M5-02 容器初始化：允许被 docker-entrypoint-initdb.d 从空库执行
CREATE DATABASE IF NOT EXISTS ktv_store_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE ktv_store_db;

INSERT IGNORE INTO room_type (id, name, min_capacity, max_capacity, remark) VALUES
  (900000000000000001, '小包', 2, 4, '演示数据'),
  (900000000000000002, '中包', 4, 7, '演示数据'),
  (900000000000000003, '大包', 7, 12, '演示数据');

INSERT IGNORE INTO set_meal (id, name, duration_minutes, price, status) VALUES
  (920000000000000001, '2小时套餐', 120, 5900, 'ON_SALE'),
  (920000000000000002, '3小时套餐', 180, 7900, 'ON_SALE'),
  (920000000000000003, '4小时套餐', 240, 9900, 'ON_SALE');

INSERT IGNORE INTO set_meal_room_type (set_meal_id, room_type_id) VALUES
  (920000000000000001, 900000000000000001),
  (920000000000000001, 900000000000000002),
  (920000000000000001, 900000000000000003),
  (920000000000000002, 900000000000000001),
  (920000000000000002, 900000000000000002),
  (920000000000000002, 900000000000000003),
  (920000000000000003, 900000000000000001),
  (920000000000000003, 900000000000000002),
  (920000000000000003, 900000000000000003);

INSERT INTO room (id, store_id, name, room_type_id, status, remark)
SELECT UUID_SHORT(), s.id, t.room_name, t.type_id, 'ENABLED', '演示数据'
FROM store s
CROSS JOIN (
  SELECT 'V101' AS room_name, 900000000000000001 AS type_id
  UNION ALL SELECT 'V201', 900000000000000002
  UNION ALL SELECT 'V301', 900000000000000003
) t
WHERE s.deleted = 0
  AND NOT EXISTS (
    SELECT 1 FROM room r
    WHERE r.store_id = s.id AND r.name = t.room_name AND r.deleted = 0
  );
