package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.TokenClaims;
import com.tiggle.core.auth.domain.TokenType;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authorization Bearer 헤더의 Access Token을 검증하고 블랙리스트와 최신 회원 상태를 확인해 SecurityContext를 설정합니다.
 *
 * <p>서블릿 컨테이너의 필터 자동 중복 등록을 막기 위해 빈으로 직접 노출하지 않고 {@link SecurityConfig}에서 필터 체인에만 등록합니다.
 */
@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final List<RequestMatcher> SKIP_FILTER_MATCHERS = buildSkipFilterMatchers();

    private final JwtTokenProvider jwtTokenProvider;
    private final AccessTokenBlacklistStore blacklistStore;
    private final MemberRepository memberRepository;
    private final AuthenticationEntryPoint authenticationEntryPoint;
    private final SecurityErrorResponseWriter securityErrorResponseWriter;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return SKIP_FILTER_MATCHERS.stream().anyMatch(matcher -> matcher.matches(request));
    }

    private static List<RequestMatcher> buildSkipFilterMatchers() {
        PathPatternRequestMatcher.Builder builder = PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> matchers = new ArrayList<>();
        matchers.add(builder.matcher(HttpMethod.POST, SecurityConfig.TOKEN_REFRESH_PATH));
        for (String pattern : SecurityConfig.PUBLIC_ENDPOINTS) {
            matchers.add(builder.matcher(pattern));
        }
        return List.copyOf(matchers);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorizationHeader == null
                || !authorizationHeader.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            failAuthentication(request, response, new JwtAuthenticationException(AuthErrorCode.INVALID_TOKEN));
            return;
        }

        try {
            TokenClaims claims = jwtTokenProvider.parse(token, TokenType.ACCESS);
            if (blacklistStore.isRevoked(claims.jti(), claims.memberId(), claims.issuedAt())) {
                log.warn(
                        "무효화된 액세스 토큰으로 접근을 시도했습니다. memberId={}, jti={}, uri={}",
                        claims.memberId(),
                        claims.jti(),
                        request.getRequestURI());
                failAuthentication(request, response, new JwtAuthenticationException(AuthErrorCode.INVALID_TOKEN));
                return;
            }

            Member member = memberRepository.findById(claims.memberId()).orElse(null);
            if (member == null || member.getStatus() != MemberStatus.ACTIVE) {
                log.warn(
                        "유효하지 않거나 탈퇴한 회원의 토큰으로 접근을 시도했습니다. memberId={}, status={}, uri={}",
                        claims.memberId(),
                        member == null ? "NOT_FOUND" : member.getStatus(),
                        request.getRequestURI());
                failAuthentication(request, response, new JwtAuthenticationException(AuthErrorCode.INVALID_TOKEN));
                return;
            }

            AuthenticatedMember principal =
                    new AuthenticatedMember(member.getId(), member.getRole(), claims.jti(), claims.expiresAt());
            List<SimpleGrantedAuthority> authorities = List.of(
                    new SimpleGrantedAuthority("ROLE_" + member.getRole().name()));
            UsernamePasswordAuthenticationToken authentication =
                    UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities);
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
        } catch (BusinessException ex) {
            failAuthentication(request, response, new JwtAuthenticationException(ex.getErrorCode(), ex));
            return;
        } catch (RuntimeException ex) {
            SecurityContextHolder.clearContext();
            log.error("JWT 인증 처리 중 예기치 않은 인프라 오류가 발생했습니다. uri={}", request.getRequestURI(), ex);
            securityErrorResponseWriter.write(response, CommonErrorCode.INTERNAL_ERROR, request.getRequestURI());
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void failAuthentication(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException, ServletException {
        SecurityContextHolder.clearContext();
        authenticationEntryPoint.commence(request, response, exception);
    }
}
