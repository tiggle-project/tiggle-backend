-- Refresh Token 원자적 회전 및 재사용 탐지 Lua 스크립트
-- KEYS[1]: 기존 토큰 키 (auth:rt:{oldJti})
-- KEYS[2]: 새 토큰 키 (auth:rt:{newJti})
-- KEYS[3]: 사용자 세션 인덱스 ZSET 키 (auth:user-rt:{memberId})
-- KEYS[4]: 사용자 Access Token 일괄 무효화 기준 시각 키 (auth:revoked-before:{memberId})
-- ARGV[1]: 회원 ID 문자열
-- ARGV[2]: 새 토큰 jti
-- ARGV[3]: 새 토큰 TTL (밀리초)
-- ARGV[4]: 토큰 키 접두사 (auth:rt:)
-- ARGV[5]: 현재 시각 (epoch millis)
-- ARGV[6]: 새 토큰 만료 시각 (epoch millis)
-- ARGV[7]: Access Token TTL (밀리초)

local oldKey = KEYS[1]
local newKey = KEYS[2]
local userIndexKey = KEYS[3]
local revokedBeforeKey = KEYS[4]

local memberId = ARGV[1]
local newJti = ARGV[2]
local ttlMillis = tonumber(ARGV[3])
local tokenKeyPrefix = ARGV[4]
local nowEpochMillis = ARGV[5]
local expiresAtEpochMillis = ARGV[6]
local accessTokenTtlMillis = tonumber(ARGV[7])

local activeValue = "ACTIVE:" .. memberId
local usedValue = "USED:" .. memberId

local current = redis.call("GET", oldKey)
if not current then
    return "NOT_FOUND"
end

if current == usedValue then
    local jtis = redis.call("ZRANGE", userIndexKey, 0, -1)
    for _, jti in ipairs(jtis) do
        redis.call("DEL", tokenKeyPrefix .. jti)
    end
    redis.call("DEL", oldKey)
    redis.call("DEL", userIndexKey)
    -- 요청이 Lua 실행 전에 지연되어 과거 nowEpochMillis를 전달하더라도 실행 시점의 Redis 시각과 기존 기준 시각 중 최댓값을 기록합니다.
    local redisTime = redis.call("TIME")
    local redisNowMillis = tonumber(redisTime[1]) * 1000 + math.floor(tonumber(redisTime[2]) / 1000)
    local effectiveRevokedBefore = math.max(tonumber(nowEpochMillis), redisNowMillis)
    local existingRevokedBefore = tonumber(redis.call("GET", revokedBeforeKey))
    if existingRevokedBefore and existingRevokedBefore > effectiveRevokedBefore then
        effectiveRevokedBefore = existingRevokedBefore
    end
    redis.call("PSETEX", revokedBeforeKey, accessTokenTtlMillis, string.format("%.0f", effectiveRevokedBefore))
    return "REUSED"
end

if current ~= activeValue then
    return "NOT_FOUND"
end

redis.call("SET", oldKey, usedValue, "KEEPTTL")
redis.call("PSETEX", newKey, ttlMillis, activeValue)
redis.call("ZREMRANGEBYSCORE", userIndexKey, "-inf", nowEpochMillis)
redis.call("ZADD", userIndexKey, expiresAtEpochMillis, newJti)
redis.call("PEXPIRE", userIndexKey, ttlMillis)
return "ROTATED"
