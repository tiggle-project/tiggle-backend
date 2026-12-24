package com.tiggle.core.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OpenApiIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("GET /v3/api-docs가 200 OK와 OpenAPI 3 스펙 및 Info 메타데이터를 반환한다")
    void apiDocsReturnsOpenApiSpec() throws Exception {
        ResponseEntity<String> response = restTemplate.getForEntity("/v3/api-docs", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();

        JsonNode root = objectMapper.readTree(response.getBody());
        assertThat(root.path("openapi").asText()).startsWith("3.");
        assertThat(root.path("info").path("title").asText()).isEqualTo("Tiggle Ticketing Core API");
        assertThat(root.path("info").path("version").asText()).isEqualTo("v1");

        JsonNode bearerAuth = root.path("components").path("securitySchemes").path("bearerAuth");
        assertThat(bearerAuth.path("type").asText()).isEqualTo("http");
        assertThat(bearerAuth.path("scheme").asText()).isEqualTo("bearer");
        assertThat(bearerAuth.path("bearerFormat").asText()).isEqualTo("JWT");
        assertThat(root.path("security").toString()).contains("bearerAuth");

        JsonNode getMyInfoOperation =
                root.path("paths").path("/api/v1/members/me").path("get");
        assertThat(getMyInfoOperation.path("summary").asText()).isEqualTo("내 정보 조회");
        assertThat(getMyInfoOperation.has("parameters")).isFalse();
    }

    @Test
    @DisplayName("공개 행사 조회 API는 OpenAPI 명세에서 전역 bearerAuth 보안 요구를 해제한다")
    void publicEventEndpointsDisableGlobalSecurityRequirement() throws Exception {
        ResponseEntity<String> response = restTemplate.getForEntity("/v3/api-docs", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode root = objectMapper.readTree(response.getBody());

        JsonNode refreshSecurity = root.path("paths")
                .path("/api/v1/auth/token/refresh")
                .path("post")
                .path("security");
        assertThat(refreshSecurity.isArray()).isTrue();
        assertThat(refreshSecurity).isEmpty();

        JsonNode searchEventsSecurity =
                root.path("paths").path("/api/v1/events").path("get").path("security");
        JsonNode getEventDetailSecurity =
                root.path("paths").path("/api/v1/events/{eventId}").path("get").path("security");
        assertThat(searchEventsSecurity.isArray()).isTrue();
        assertThat(searchEventsSecurity).isEmpty();
        assertThat(getEventDetailSecurity.isArray()).isTrue();
        assertThat(getEventDetailSecurity).isEmpty();
    }

    @Test
    @DisplayName("GET /swagger-ui/index.html이 200 OK와 Swagger UI 페이지를 반환한다")
    void swaggerUiReturnsHtmlPage() {
        ResponseEntity<String> response = restTemplate.getForEntity("/swagger-ui/index.html", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("Swagger UI");
    }
}
