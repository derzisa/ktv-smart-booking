-- seat_confirm_hold.lua：DB 提交成功后把临时 hold 转成正式占位。
-- 两步放在同一脚本里保证原子：删 hold + 写 seat 不会只做一半。
-- 幂等：hold 已过期/已不存在时，仍然把正式占位写入（DB 已经成功，座位表必须补上）。
--
-- 输入：
--   KEYS[1] = ktv:booking:booked:{roomId}
--   KEYS[2] = ktv:booking:hold:{roomId}
--   ARGV[1] = startMs
--   ARGV[2] = endMs
--   ARGV[3] = holdId
--   ARGV[4] = bookingId
--   ARGV[5] = expiresAtMs（PENDING_PAYMENT 用 DB 的 expires_at 毫秒；非 PENDING 传 0）
-- 输出：1。

local seatKey = KEYS[1]
local holdKey = KEYS[2]
local holdId = ARGV[3]
-- ARGV[1] 是 Java 传来的精确毫秒字符串，直接作为 score 边界与 score
local startStr = ARGV[1]

-- 第 1 步：删掉本次 hold（按 startMs + holdId 精确匹配）
local holdMembers = redis.call('ZRANGEBYSCORE', holdKey, startStr, startStr)
for _, member in ipairs(holdMembers) do
    local _, hid = string.match(member, '^([^|]+)|([^|]+)|([^|]+)$')
    if hid ~= nil and hid == holdId then
        redis.call('ZREM', holdKey, member)
    end
end

-- 第 2 步：写入正式占位。member 格式与重建器/写时同步完全一致：endMs|bookingId|expiresAtMs
--         直接用 Java 传来的精确字符串拼接，避免 Lua 数值格式化把大毫秒数截断
local seatMember = ARGV[2] .. '|' .. ARGV[4] .. '|' .. ARGV[5]
redis.call('ZADD', seatKey, startStr, seatMember)
return 1
