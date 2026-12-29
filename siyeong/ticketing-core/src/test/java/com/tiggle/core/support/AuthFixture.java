package com.tiggle.core.support;

import com.tiggle.core.auth.application.TokenPair;
import com.tiggle.core.auth.application.TokenService;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** 테스트에서 회원과 토큰을 빠르게 만들기 위한 도우미 */
@Component
public class AuthFixture {

    private final MemberRepository memberRepository;
    private final TokenService tokenService;
    private final StringRedisTemplate redisTemplate;

    public AuthFixture(
            MemberRepository memberRepository, TokenService tokenService, StringRedisTemplate redisTemplate) {
        this.memberRepository = memberRepository;
        this.tokenService = tokenService;
        this.redisTemplate = redisTemplate;
    }

    public Member member(Role role) {
        String providerId = UUID.randomUUID().toString();
        Member member = Member.registerBuyer(SocialProvider.GOOGLE, providerId, providerId + "@example.com", "테스트회원");
        // 관리자 권한은 API로 줄 수 없어서 테스트에서는 엔티티로 직접 지정
        member.changeRole(role);
        return memberRepository.save(member);
    }

    public TokenPair login(Member member) {
        return tokenService.issue(member.getId());
    }

    public void clear() {
        memberRepository.deleteAll();
        var keys = redisTemplate.keys("auth:*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    public static String bearer(TokenPair tokenPair) {
        return "Bearer " + tokenPair.accessToken();
    }
}
