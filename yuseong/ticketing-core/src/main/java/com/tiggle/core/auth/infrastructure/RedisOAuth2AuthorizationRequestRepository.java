package com.tiggle.core.auth.infrastructure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.stereotype.Component;

/** Stateless 환경에서 브라우저 바인딩 쿠키와 함께 OAuth2 인가 요청을 Redis에 일시 저장하고 일회성으로 소비하는 저장소입니다. */
@Slf4j
@Component
@EnableConfigurationProperties(AuthCookieProperties.class)
public class RedisOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    static final String KEY_PREFIX = "auth:oauth2-req:";
    static final String BINDING_COOKIE_NAME = "oauth2_auth_request_binding";
    static final String BINDING_COOKIE_PATH = "/login/oauth2/code";

    private static final String SAME_SITE_LAX = "Lax";
    private static final int BINDING_TOKEN_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final AuthCookieProperties cookieProperties;
    private final Duration requestTtl;

    public RedisOAuth2AuthorizationRequestRepository(
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper,
            AuthCookieProperties cookieProperties,
            @Value("${tiggle.auth.oauth2-request-ttl:5m}") Duration requestTtl) {
        if (requestTtl == null || requestTtl.isZero() || requestTtl.isNegative()) {
            throw new IllegalArgumentException("OAuth2 인가 요청 TTL은 0보다 커야 합니다.");
        }
        this.stringRedisTemplate = Objects.requireNonNull(stringRedisTemplate, "stringRedisTemplate must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.cookieProperties = Objects.requireNonNull(cookieProperties, "cookieProperties must not be null");
        this.requestTtl = requestTtl;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        String state = extractState(request);
        String bindingToken = extractBindingToken(request);
        if (state == null || bindingToken == null) {
            return null;
        }
        String payload = stringRedisTemplate.opsForValue().get(buildKey(bindingToken, state));
        return deserialize(state, payload);
    }

    @Override
    public void saveAuthorizationRequest(
            OAuth2AuthorizationRequest authorizationRequest, HttpServletRequest request, HttpServletResponse response) {
        if (authorizationRequest == null) {
            removeAuthorizationRequest(request, response);
            return;
        }
        String state = authorizationRequest.getState();
        if (state == null || state.isBlank()) {
            throw new IllegalArgumentException("OAuth2 인가 요청 state 값이 비어 있습니다.");
        }
        String bindingToken = generateBindingToken();
        String payload = serialize(StoredOAuth2AuthorizationRequest.from(authorizationRequest));
        stringRedisTemplate.opsForValue().set(buildKey(bindingToken, state), payload, requestTtl);
        response.addHeader(
                HttpHeaders.SET_COOKIE, createBindingCookie(bindingToken).toString());
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request, HttpServletResponse response) {
        String state = extractState(request);
        String bindingToken = extractBindingToken(request);
        if (state == null || bindingToken == null) {
            return null;
        }
        String payload = stringRedisTemplate.opsForValue().getAndDelete(buildKey(bindingToken, state));
        if (payload == null) {
            return null;
        }
        response.addHeader(HttpHeaders.SET_COOKIE, expireBindingCookie().toString());
        return deserialize(state, payload);
    }

    private String extractState(HttpServletRequest request) {
        String state = request.getParameter(OAuth2ParameterNames.STATE);
        if (state == null || state.isBlank()) {
            return null;
        }
        return state;
    }

    private String extractBindingToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (BINDING_COOKIE_NAME.equals(cookie.getName())) {
                String value = cookie.getValue();
                return (value == null || value.isBlank()) ? null : value;
            }
        }
        return null;
    }

    private String generateBindingToken() {
        byte[] randomBytes = new byte[BINDING_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private ResponseCookie createBindingCookie(String bindingToken) {
        return ResponseCookie.from(BINDING_COOKIE_NAME, bindingToken)
                .httpOnly(true)
                .secure(cookieProperties.secure())
                .sameSite(SAME_SITE_LAX)
                .path(BINDING_COOKIE_PATH)
                .maxAge(requestTtl)
                .build();
    }

    private ResponseCookie expireBindingCookie() {
        return ResponseCookie.from(BINDING_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieProperties.secure())
                .sameSite(SAME_SITE_LAX)
                .path(BINDING_COOKIE_PATH)
                .maxAge(Duration.ZERO)
                .build();
    }

    private String buildKey(String bindingToken, String state) {
        return KEY_PREFIX + bindingToken + ":" + state;
    }

    private String serialize(StoredOAuth2AuthorizationRequest dto) {
        try {
            return objectMapper.writeValueAsString(dto);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("OAuth2 인가 요청 직렬화에 실패했습니다.", ex);
        }
    }

    private OAuth2AuthorizationRequest deserialize(String state, String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        try {
            StoredOAuth2AuthorizationRequest dto =
                    objectMapper.readValue(payload, StoredOAuth2AuthorizationRequest.class);
            return dto.toAuthorizationRequest();
        } catch (JsonProcessingException ex) {
            log.warn("저장된 OAuth2 인가 요청 역직렬화에 실패했습니다. state={}", state, ex);
            return null;
        }
    }

    @Builder
    private record StoredOAuth2AuthorizationRequest(
            String authorizationUri,
            String clientId,
            String redirectUri,
            Set<String> scopes,
            String state,
            Map<String, Object> additionalParameters,
            String authorizationRequestUri,
            Map<String, Object> attributes) {

        private static StoredOAuth2AuthorizationRequest from(OAuth2AuthorizationRequest request) {
            return StoredOAuth2AuthorizationRequest.builder()
                    .authorizationUri(request.getAuthorizationUri())
                    .clientId(request.getClientId())
                    .redirectUri(request.getRedirectUri())
                    .scopes(new LinkedHashSet<>(request.getScopes()))
                    .state(request.getState())
                    .additionalParameters(new LinkedHashMap<>(request.getAdditionalParameters()))
                    .authorizationRequestUri(request.getAuthorizationRequestUri())
                    .attributes(new LinkedHashMap<>(request.getAttributes()))
                    .build();
        }

        private OAuth2AuthorizationRequest toAuthorizationRequest() {
            OAuth2AuthorizationRequest.Builder builder = OAuth2AuthorizationRequest.authorizationCode()
                    .authorizationUri(authorizationUri)
                    .clientId(clientId)
                    .redirectUri(redirectUri)
                    .scopes(scopes == null ? Set.of() : scopes)
                    .state(state)
                    .additionalParameters(additionalParameters == null ? Map.of() : additionalParameters)
                    .attributes(attributes == null ? Map.of() : attributes);
            if (authorizationRequestUri != null) {
                builder.authorizationRequestUri(authorizationRequestUri);
            }
            return builder.build();
        }
    }
}
