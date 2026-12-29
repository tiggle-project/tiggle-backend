package com.tiggle.core.auth.infrastructure.security;

import com.tiggle.core.auth.application.AccessTokenBlacklist;
import com.tiggle.core.auth.application.SessionVersionStore;
import com.tiggle.core.auth.application.TokenProvider;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.infrastructure.oauth.OAuth2LoginFailureHandler;
import com.tiggle.core.auth.infrastructure.oauth.OAuth2LoginSuccessHandler;
import com.tiggle.core.auth.infrastructure.token.JwtProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            TokenProvider tokenProvider,
            AccessTokenBlacklist accessTokenBlacklist,
            SessionVersionStore sessionVersionStore,
            MemberRepository memberRepository,
            OAuth2LoginSuccessHandler successHandler,
            OAuth2LoginFailureHandler failureHandler,
            JsonAuthenticationEntryPoint authenticationEntryPoint,
            JsonAccessDeniedHandler accessDeniedHandler)
            throws Exception {
        // 1. 필터를 빈으로 등록하면 서블릿 필터로도 한 번 더 걸리므로 여기서 직접 생성
        JwtAuthenticationFilter jwtAuthenticationFilter =
                new JwtAuthenticationFilter(tokenProvider, accessTokenBlacklist, sessionVersionStore, memberRepository);

        http
                // 2. 토큰 기반 API라 세션 로그인·CSRF·폼 로그인을 쓰지 않음
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 3. 경로별 권한(AUTH-07). 주최자의 "자기 행사만 수정" 검사는 M1-2에서 행사와 함께 구현
                .authorizeHttpRequests(auth -> auth.requestMatchers(
                                "/oauth2/**",
                                "/login/oauth2/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/actuator/health")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/token/refresh")
                        .permitAll()
                        .requestMatchers("/api/v1/admin/**")
                        .hasRole(Role.ADMIN.name())
                        .requestMatchers("/api/v1/organizer/**")
                        .hasRole(Role.ORGANIZER.name())
                        .anyRequest()
                        .authenticated())
                // 4. 소셜 로그인은 Spring 기본 흐름을 쓰고, 성공하면 우리 토큰을 JSON으로 돌려줌
                .oauth2Login(oauth2 -> oauth2.successHandler(successHandler).failureHandler(failureHandler))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
