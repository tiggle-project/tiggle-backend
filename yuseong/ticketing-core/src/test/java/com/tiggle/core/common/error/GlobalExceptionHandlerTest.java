package com.tiggle.core.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tiggle.core.common.config.TimeConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(
        controllers = {
            GlobalExceptionHandlerTest.TestController.class,
            GlobalExceptionHandlerTest.MethodValidationController.class
        },
        excludeAutoConfiguration = {
            SecurityAutoConfiguration.class,
            SecurityFilterAutoConfiguration.class,
            OAuth2ClientAutoConfiguration.class,
            OAuth2ClientWebSecurityAutoConfiguration.class
        },
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "com\\.tiggle\\.core\\.auth\\..*"))
@Import({
    TimeConfig.class,
    GlobalExceptionHandler.class,
    ProblemDetailFactory.class,
    GlobalExceptionHandlerTest.TestController.class,
    GlobalExceptionHandlerTest.MethodValidationController.class
})
class GlobalExceptionHandlerTest {

    private static final String UTC_ISO_8601_PATTERN = "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z$";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("BusinessException 발생 시 RFC 9457 ProblemDetail을 반환하고 errors 필드는 포함하지 않는다")
    void businessExceptionReturnsProblemDetailWithoutErrors() throws Exception {
        mockMvc.perform(get("/test/business"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("이미 선점된 좌석입니다."))
                .andExpect(jsonPath("$.instance").value("/test/business"))
                .andExpect(jsonPath("$.code").value("TEST_SEAT_ALREADY_HELD"))
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_ISO_8601_PATTERN)))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    @DisplayName("@Valid 요청 본문 검증 실패 시 400과 field, reason 목록을 반환한다")
    void methodArgumentNotValidReturnsFieldErrors() throws Exception {
        mockMvc.perform(post("/test/valid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value(CommonErrorCode.INVALID_INPUT.getDefaultMessage()))
                .andExpect(jsonPath("$.instance").value("/test/valid"))
                .andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"))
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_ISO_8601_PATTERN)))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("email", "quantity")))
                .andExpect(jsonPath("$.errors[*].reason", containsInAnyOrder("이메일은 필수입니다.", "수량은 필수입니다.")));
    }

    @Test
    @DisplayName("@Validated 파라미터 검증 실패 시 400과 errors 배열을 반환한다")
    void constraintViolationReturnsFieldErrors() throws Exception {
        mockMvc.perform(get("/test/validated").param("id", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value("/test/validated"))
                .andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"))
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].reason").value("ID는 1 이상이어야 합니다."));
    }

    @Test
    @DisplayName("@Validated 없는 컨트롤러의 메서드 파라미터 검증 실패 시 400과 errors 배열을 반환한다")
    void handlerMethodValidationReturnsFieldErrors() throws Exception {
        mockMvc.perform(get("/test/method-validation/0").param("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value("/test/method-validation/0"))
                .andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("memberId", "page")))
                .andExpect(jsonPath("$.errors[*].reason", containsInAnyOrder("회원 ID는 양수여야 합니다.", "페이지는 1 이상이어야 합니다.")));
    }

    @Test
    @DisplayName("ProblemDetailFactory는 주입받은 Clock의 시각을 timestamp로 기록한다")
    void problemDetailFactoryUsesInjectedClock() {
        Instant fixedTime = Instant.parse("2026-12-09T09:30:00Z");
        ProblemDetailFactory factory = new ProblemDetailFactory(Clock.fixed(fixedTime, ZoneOffset.UTC));

        ProblemDetail problemDetail = factory.create(CommonErrorCode.INVALID_INPUT, null, "/test/clock");

        assertThat(problemDetail.getProperties()).containsEntry("timestamp", fixedTime);
    }

    @Test
    @DisplayName("잘못된 JSON 본문 요청 시 400과 COMMON_INVALID_INPUT을 반환한다")
    void malformedJsonReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/test/valid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.instance").value("/test/valid"))
                .andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value(CommonErrorCode.INVALID_INPUT.getDefaultMessage()))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    @DisplayName("ObjectOptimisticLockingFailureException 발생 시 409 Conflict와 COMMON_CONFLICT를 반환한다")
    void optimisticLockingFailureReturnsConflict() throws Exception {
        mockMvc.perform(get("/test/optimistic-lock"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.instance").value("/test/optimistic-lock"))
                .andExpect(jsonPath("$.code").value("COMMON_CONFLICT"))
                .andExpect(jsonPath("$.detail").value(CommonErrorCode.CONFLICT.getDefaultMessage()))
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_ISO_8601_PATTERN)));
    }

    @Test
    @DisplayName("JSON 본문이 필요한 엔드포인트에 text/plain으로 요청하면 415 Unsupported Media Type ProblemDetail을 반환한다")
    void unsupportedMediaTypeReturns415ProblemDetail() throws Exception {
        mockMvc.perform(post("/test/valid").contentType(MediaType.TEXT_PLAIN).content("plain text"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.title").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.instance").value("/test/valid"))
                .andExpect(jsonPath("$.code").value("COMMON_UNSUPPORTED_MEDIA_TYPE"))
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_ISO_8601_PATTERN)));
    }

    @Test
    @DisplayName("지원하지 않는 Accept 헤더 요청 시 500 대신 406 Not Acceptable을 보존해 응답한다")
    void notAcceptableReturns406WithoutFallingBackTo500() throws Exception {
        mockMvc.perform(get("/test/json-only").accept(MediaType.APPLICATION_XML))
                .andExpect(status().isNotAcceptable());
    }

    @Test
    @DisplayName("CommonErrorCode에 없는 ErrorResponse 예외도 원래 HTTP 상태 코드와 헤더를 보존하고 COMMON_HTTP_{status}를 반환한다")
    void customErrorResponsePreservesStatusHeadersAndFallbackCode() throws Exception {
        mockMvc.perform(get("/test/error-response"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "60"))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.instance").value("/test/error-response"))
                .andExpect(jsonPath("$.code").value("COMMON_HTTP_413"))
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_ISO_8601_PATTERN)));
    }

    @Test
    @DisplayName("지원하지 않는 HTTP 메서드 요청 시 405 ProblemDetail 응답에 Allow 헤더를 보존한다")
    void methodNotAllowedPreservesAllowHeader() throws Exception {
        mockMvc.perform(delete("/test/valid"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, containsString("POST")))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.instance").value("/test/valid"))
                .andExpect(jsonPath("$.code").value("COMMON_METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_ISO_8601_PATTERN)));
    }

    @Test
    @DisplayName("처리되지 않은 시스템 예외 발생 시 500과 고정 기본 메시지를 반환하고 내부 예외 메시지는 노출하지 않는다")
    void unhandledExceptionMasksInternalMessage() throws Exception {
        mockMvc.perform(get("/test/error"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.detail").value("서버 내부 오류가 발생했습니다."))
                .andExpect(jsonPath("$.instance").value("/test/error"))
                .andExpect(jsonPath("$.code").value("COMMON_INTERNAL_ERROR"))
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_ISO_8601_PATTERN)))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(content().string(not(containsString("sensitive db error"))));
    }

    @RestController
    @Validated
    static class TestController {

        @GetMapping("/test/business")
        String throwBusinessException() {
            throw new BusinessException(TestErrorCode.SEAT_ALREADY_HELD);
        }

        @PostMapping("/test/valid")
        String validateBody(@RequestBody @Valid TestRequest request) {
            return request.email();
        }

        @GetMapping("/test/validated")
        long validateParam(@RequestParam @Min(value = 1, message = "ID는 1 이상이어야 합니다.") long id) {
            return id;
        }

        @GetMapping("/test/optimistic-lock")
        String throwOptimisticLock() {
            throw new ObjectOptimisticLockingFailureException(TestRequest.class, 1L);
        }

        @GetMapping(value = "/test/json-only", produces = MediaType.APPLICATION_JSON_VALUE)
        TestRequest jsonOnly() {
            return new TestRequest("user@tiggle.dev", 1);
        }

        @GetMapping("/test/error-response")
        String throwCustomErrorResponse() {
            ErrorResponseException exception = new ErrorResponseException(HttpStatus.PAYLOAD_TOO_LARGE);
            exception.getHeaders().set(HttpHeaders.RETRY_AFTER, "60");
            throw exception;
        }

        @GetMapping("/test/error")
        String throwUnhandledException() {
            throw new RuntimeException("sensitive db error");
        }
    }

    @RestController
    static class MethodValidationController {

        @GetMapping("/test/method-validation/{memberId}")
        long validateMethodParameters(
                @PathVariable @Positive(message = "회원 ID는 양수여야 합니다.") long memberId,
                @RequestParam @Min(value = 1, message = "페이지는 1 이상이어야 합니다.") int page) {
            return memberId + page;
        }
    }

    record TestRequest(
            @NotBlank(message = "이메일은 필수입니다.") String email,
            @NotNull(message = "수량은 필수입니다.") Integer quantity) {}

    @Getter
    @RequiredArgsConstructor
    enum TestErrorCode implements ErrorCode {
        SEAT_ALREADY_HELD(HttpStatus.CONFLICT, "TEST_SEAT_ALREADY_HELD", "이미 선점된 좌석입니다.");

        private final HttpStatus status;
        private final String code;
        private final String defaultMessage;
    }
}
