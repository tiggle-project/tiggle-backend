package com.tiggle.core.auth.infrastructure.token;

import com.tiggle.core.auth.application.RefreshTokenStore;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Refresh Token을 Redis에 둔다(siyeong/docs/adr/ADR-001).
 *
 * <ul>
 *   <li>{@code auth:rt:{jti}}: 해시(memberId, state). state는 ACTIVE 또는 USED. TTL은 토큰 수명과 같다.
 *   <li>{@code auth:member-rt:{memberId}}: 회원의 jti 집합. 모든 세션을 끊을 때 쓴다.
 * </ul>
 */
@Component
public class RedisRefreshTokenStore implements RefreshTokenStore {

    private static final String ACTIVE = "ACTIVE";

    // 확인과 상태 변경을 한 번에 실행해, 같은 토큰으로 동시에 재발급을 요청해도 한 요청만 ROTATED를 받게 함
    private static final RedisScript<String> CONSUME_SCRIPT = new DefaultRedisScript<>("""
            local state = redis.call('HGET', KEYS[1], 'state')
            if not state then return 'NOT_FOUND' end
            if redis.call('HGET', KEYS[1], 'memberId') ~= ARGV[1] then return 'NOT_FOUND' end
            if state == 'USED' then return 'REUSED' end
            redis.call('HSET', KEYS[1], 'state', 'USED')
            return 'ROTATED'
            """, String.class);

    private final StringRedisTemplate redisTemplate;

    public RedisRefreshTokenStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public void save(String jti, Long memberId, Duration ttl) {
        // 1. 토큰 상태 저장 후 토큰 수명만큼 TTL 설정
        String tokenKey = tokenKey(jti);
        redisTemplate.opsForHash().put(tokenKey, "memberId", String.valueOf(memberId));
        redisTemplate.opsForHash().put(tokenKey, "state", ACTIVE);
        redisTemplate.expire(tokenKey, ttl);

        // 2. 회원별 집합에 추가. 집합은 가장 최근 토큰 수명만큼 유지
        String memberKey = memberKey(memberId);
        redisTemplate.opsForSet().add(memberKey, jti);
        redisTemplate.expire(memberKey, ttl);
    }

    @Override
    public ConsumeResult consume(String jti, Long memberId) {
        String result = redisTemplate.execute(CONSUME_SCRIPT, List.of(tokenKey(jti)), String.valueOf(memberId));
        return ConsumeResult.valueOf(result);
    }

    @Override
    public boolean exists(String jti) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(tokenKey(jti)));
    }

    @Override
    public void delete(String jti, Long memberId) {
        redisTemplate.delete(tokenKey(jti));
        redisTemplate.opsForSet().remove(memberKey(memberId), jti);
    }

    @Override
    public void deleteAll(Long memberId) {
        // 1. 회원의 모든 토큰(사용한 토큰 포함)과 집합 자체를 지움
        String memberKey = memberKey(memberId);
        Set<String> jtis = redisTemplate.opsForSet().members(memberKey);
        if (jtis != null && !jtis.isEmpty()) {
            redisTemplate.delete(
                    jtis.stream().map(RedisRefreshTokenStore::tokenKey).toList());
        }
        redisTemplate.delete(memberKey);
    }

    private static String tokenKey(String jti) {
        return "auth:rt:" + jti;
    }

    private static String memberKey(Long memberId) {
        return "auth:member-rt:" + memberId;
    }
}
