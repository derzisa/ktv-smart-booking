-- seat_release_hold.lua：DB 否决/异常/锁失败时撤销本次 hold。
-- 幂等：hold 已被 TTL 清掉或已被转正，也返回 0，不报错。
--
-- 输入：
--   KEYS[1] = ktv:booking:hold:{roomId}
--   ARGV[1] = startMs
--   ARGV[2] = holdId
-- 输出：实际删除的条数。

local holdKey = KEYS[1]
local holdId = ARGV[2]
-- ARGV[1] 是 Java 传来的精确毫秒字符串，直接作为 ZRANGEBYSCORE 的 score 边界
local startStr = ARGV[1]

-- 第 1 步：只取 score 恰好等于 startMs 的 hold（同一开始时间可能有多条不同请求的 hold）
local members = redis.call('ZRANGEBYSCORE', holdKey, startStr, startStr)
local removed = 0

-- 第 2 步：按 holdId 精确匹配后删除，避免误删同一时段的别人的 hold
for _, member in ipairs(members) do
    local _, hid = string.match(member, '^([^|]+)|([^|]+)|([^|]+)$')
    if hid ~= nil and hid == holdId then
        removed = removed + redis.call('ZREM', holdKey, member)
    end
end
return removed
