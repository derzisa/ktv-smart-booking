-- M5-02 Guard 行初始化（仅容器初始化；设计文档 §18 要求每个包厢一条稳定 Guard 记录）
-- 空库初始化时 room_booking_guard 是空的；不补这一步，创建预约会因拿不到行锁返回 40401。
-- 幂等：INSERT IGNORE（room_id 是主键）。

USE ktv_transaction_db;

INSERT IGNORE INTO room_booking_guard (room_id)
SELECT id FROM ktv_store_db.room WHERE deleted = 0;
