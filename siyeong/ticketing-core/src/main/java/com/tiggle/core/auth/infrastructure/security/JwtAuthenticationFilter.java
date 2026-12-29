package com.tiggle.core.auth.infrastructure.security;

import com.tiggle.core.auth.application.AccessTokenBlacklist;
import com.tiggle.core.auth.application.AuthErrorCode;
import com.tiggle.core.auth.application.AuthException;
import com.tiggle.core.auth.application.LoginMember;
import com.tiggle.core.auth.application.SessionVersionStore;
import com.tiggle.core.auth.application.TokenClaims;
import com.tiggle.core.auth.application.TokenProvider;
import com.tiggle.core.auth.application.TokenType;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authorization 헤더의 Access Token을 확인해 SecurityContext에 로그인 회원을 넣는다.
 * 토큰이 없으면 그냥 넘기고(익명), 토큰이 잘못됐으면 오류 코드를 요청에 남긴 뒤 넘겨서
 * 보호된 경로라면 {@link JsonAuthenticationEntryPoint}가 401로 응답하게 한다.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String ERROR_CODE_ATTRIBUTE = JwtAuthenticationFilter.class.getName() + ".errorCode";

    private static final String BEARER_PREFIX = "Bearer ";

    private final TokenProvider tokenProvider;
    private final AccessTokenBlacklist accessTokenBlacklist;
    private final SessionVersionStore sessionVersionStore;
    private final MemberRepository memberRepository;

    public JwtAuthenticationFilter(
            TokenProvider tokenProvider,
            AccessTokenBlacklist accessTokenBlacklist,
            SessionVersionStore sessionVersionStore,
            MemberRepository memberRepository) {
        this.tokenProvider = tokenProvider;
        this.accessTokenBlacklist = accessTokenBlacklist;
        this.sessionVersionStore = sessionVersionStore;
        this.memberRepository = memberRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            try {
                authenticate(header.substring(BEARER_PREFIX.length()));
            } catch (AuthException e) {
                SecurityContextHolder.clearContext();
                request.setAttribute(ERROR_CODE_ATTRIBUTE, e.errorCode());
            }
        }
        chain.doFilter(request, response);
    }

    private void authenticate(String token) {
        // 1. 서명·만료 확인
        TokenClaims claims = tokenProvider.parse(token, TokenType.ACCESS);

        // 2. 로그아웃·탈퇴로 블랙리스트에 오른 토큰이거나, 모든 세션을 끊은 뒤의 옛 토큰이면 거절
        if (accessTokenBlacklist.contains(claims.jti())
                || claims.sessionVersion() < sessionVersionStore.current(claims.memberId())) {
            throw new AuthException(AuthErrorCode.REVOKED_ACCESS_TOKEN);
        }

        // 3. 권한은 토큰이 아니라 DB에서 읽어서, 관리자가 바꾼 권한이 다음 요청부터 바로 적용되게 함
        Member member = memberRepository
                .findById(claims.memberId())
                .filter(Member::isActive)
                .orElseThrow(() -> new AuthException(AuthErrorCode.REVOKED_ACCESS_TOKEN));

        LoginMember loginMember = new LoginMember(member.getId(), member.getRole(), claims.jti(), claims.expiresAt());
        UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(
                loginMember,
                null,
                List.of(new SimpleGrantedAuthority(member.getRole().authority())));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
