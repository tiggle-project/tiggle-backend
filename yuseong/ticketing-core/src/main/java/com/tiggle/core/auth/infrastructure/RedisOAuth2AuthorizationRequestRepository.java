package com.tiggle.core.auth.infrastructure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.stereotype.Component;

/** Stateless 환경에서 OAuth2 인가 요청을 Redis에 일시 저장하고 일회성으로 소비하는 저장소입니다. */
@Slf4j
@Component
public class RedisOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    static final String KEY_PREFIX = "auth:oauth2-req:";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final Duration requestTtl;

    public RedisOAuth2AuthorizationRequestRepository(
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper,
            @Value("${tiggle.auth.oauth2-request-ttl:5m}") Duration requestTtl) {
        if (requestTtl == null || requestTtl.isZero() || requestTtl.isNegative()) {
            throw new IllegalArgumentException("OAuth2 인가 요청 TTL은 0보다 커야 합니다.");
        }
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.requestTtl = requestTtl;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        String state = extractState(request);
        if (state == null) {
            return null;
        }
        String payload = stringRedisTemplate.opsForValue().get(buildKey(state));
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
        String payload = serialize(StoredOAuth2AuthorizationRequest.from(authorizationRequest));
        stringRedisTemplate.opsForValue().set(buildKey(state), payload, requestTtl);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request, HttpServletResponse response) {
        String state = extractState(request);
        if (state == null) {
            return null;
        }
        String payload = stringRedisTemplate.opsForValue().getAndDelete(buildKey(state));
        return deserialize(state, payload);
    }

    private String extractState(HttpServletRequest request) {
        String state = request.getParameter(OAuth2ParameterNames.STATE);
        if (state == null || state.isBlank()) {
            return null;
        }
        return state;
    }

    private String buildKey(String state) {
        return KEY_PREFIX + state;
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
            return new StoredOAuth2AuthorizationRequest(
                    request.getAuthorizationUri(),
                    request.getClientId(),
                    request.getRedirectUri(),
                    new LinkedHashSet<>(request.getScopes()),
                    request.getState(),
                    new LinkedHashMap<>(request.getAdditionalParameters()),
                    request.getAuthorizationRequestUri(),
                    new LinkedHashMap<>(request.getAttributes()));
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
