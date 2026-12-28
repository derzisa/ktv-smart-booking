-- seat_hold.lua：lua 模式原子「检查 + 占位」。
-- 先查正式占位表，再查其他请求的临时 hold；都不冲突才写入本次 hold。
-- 口径与 queryConflictCount 一致（3 分钟缓冲、状态过滤、PENDING_PAYMENT 过期判断）。
--
-- 输入：
--   KEYS[1] = ktv:booking:booked:{roomId}（正式占位 ZSET）
--   KEYS[2] = ktv:booking:hold:{roomId}（临时 hold ZSET）
--   ARGV[1] = startMs
--   ARGV[2] = endMs
--   ARGV[3] = nowMs
--   ARGV[4] = bufferMs
--   ARGV[5] = holdId
--   ARGV[6] = holdTtlMs
-- 输出：1 = 占位成功，0 = 冲突。

local seatKey = KEYS[1]
local holdKey = KEYS[2]
local startMs = tonumber(ARGV[1])
local endMs = tonumber(ARGV[2])
local nowMs = tonumber(ARGV[3])
local bufferMs = tonumber(ARGV[4])
local holdId = ARGV[5]
local holdTtlMs = tonumber(ARGV[6])

local upper = endMs + bufferMs
local lowerEnd = startMs - bufferMs

-- 第 1 步：检查正式占位表（口径与 queryConflictCount 一致）
-- 毫秒时间戳用 tostring，避免 string.format('%d') 的 32 位截断
local seatCandidates = redis.call('ZRANGEBYSCORE', seatKey, '-inf', '(' .. tostring(upper))
for _, member in ipairs(seatCandidates) do
    local endStr, _, expiresStr = string.match(member, '^([^|]+)|([^|]+)|([^|]+)$')
    if endStr ~= nil then
        local existingEnd = tonumber(endStr)
        local expiresAt = tonumber(expiresStr)
        if (expiresAt == 0 or expiresAt > nowMs) and existingEnd > lowerEnd then
            return 0
        end
    end
end

-- 第 2 步：检查其他请求的临时 hold（score=startMs，member=endMs|holdId|expireAtMs）
local holdCandidates = redis.call('ZRANGEBYSCORE', holdKey, '-inf', '(' .. tostring(upper))
for _, member in ipairs(holdCandidates) do
    local endStr, _, expireStr = string.match(member, '^([^|]+)|([^|]+)|([^|]+)$')
    if endStr ~= nil then
        local existingEnd = tonumber(endStr)
        local expireAt = tonumber(expireStr)
        if expireAt <= nowMs then
            -- 第 3 步：hold 已过期（进程崩溃/没来得及 release），顺手清掉，避免永久挡位
            redis.call('ZREM', holdKey, member)
        elseif existingEnd > lowerEnd then
            -- 未过期且区间重叠 → 说明另一个请求正在占位，本次冲突
            return 0
        end
    end
end

-- 第 4 步：正式占位和 hold 都不冲突，写入本次 hold
--         ARGV[2] 是 Java 传来的精确毫秒字符串，直接拼进 member，避免数值格式化误差
local expireAtMs = nowMs + holdTtlMs
local member = ARGV[2] .. '|' .. holdId .. '|' .. tostring(expireAtMs)
redis.call('ZADD', holdKey, ARGV[1], member)
-- 第 5 步：给 hold key 续一个 TTL（hold 存活期的 4 倍），key 长期空转时自动消失，不留下空 key
redis.call('PEXPIRE', holdKey, holdTtlMs * 4)
return 1
