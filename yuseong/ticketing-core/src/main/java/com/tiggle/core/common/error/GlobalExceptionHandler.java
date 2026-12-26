package com.tiggle.core.common.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestCookieException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private final ProblemDetailFactory problemDetailFactory;

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusinessException(BusinessException ex, HttpServletRequest request) {
        ErrorCode errorCode = ex.getErrorCode();
        if (errorCode.getStatus().is5xxServerError()) {
            log.error("비즈니스 예외가 발생했습니다: code={}, uri={}", errorCode.getCode(), request.getRequestURI(), ex);
        } else if (errorCode.getStatus().is4xxClientError()) {
            log.warn(
                    "비즈니스 예외가 발생했습니다: code={}, uri={}, message={}",
                    errorCode.getCode(),
                    request.getRequestURI(),
                    ex.getMessage());
        }
        ProblemDetail problemDetail = problemDetailFactory.create(errorCode, ex.getMessage(), request.getRequestURI());
        return toProblemResponse(errorCode, problemDetail);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<FieldErrorDetail> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldErrorDetail)
                .toList();
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        log.warn("요청 본문 검증에 실패했습니다: uri={}, errorCount={}", request.getRequestURI(), errors.size());
        ProblemDetail problemDetail =
                problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), request.getRequestURI(), errors);
        return toProblemResponse(errorCode, problemDetail);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex, HttpServletRequest request) {
        List<FieldErrorDetail> errors = ex.getConstraintViolations().stream()
                .map(this::toFieldErrorDetail)
                .toList();
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        log.warn("요청 파라미터의 제약 조건 검증에 실패했습니다: uri={}, violationCount={}", request.getRequestURI(), errors.size());
        ProblemDetail problemDetail =
                problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), request.getRequestURI(), errors);
        return toProblemResponse(errorCode, problemDetail);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleHandlerMethodValidation(
            HandlerMethodValidationException ex, HttpServletRequest request) {
        List<FieldErrorDetail> errors = ex.getParameterValidationResults().stream()
                .flatMap(
                        result -> result.getResolvableErrors().stream().map(error -> toFieldErrorDetail(result, error)))
                .toList();
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        log.warn("메서드 파라미터 검증에 실패했습니다: uri={}, errorCount={}", request.getRequestURI(), errors.size());
        ProblemDetail problemDetail =
                problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), request.getRequestURI(), errors);
        return toProblemResponse(errorCode, problemDetail);
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MissingServletRequestParameterException.class,
        MethodArgumentTypeMismatchException.class,
        MissingRequestCookieException.class
    })
    public ResponseEntity<ProblemDetail> handleBadRequestException(Exception ex, HttpServletRequest request) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        log.warn("잘못된 형식의 요청이 들어왔습니다: uri={}, message={}", request.getRequestURI(), ex.getMessage());
        ProblemDetail problemDetail =
                problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), request.getRequestURI());
        return toProblemResponse(errorCode, problemDetail);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResourceFound(
            NoResourceFoundException ex, HttpServletRequest request) {
        CommonErrorCode errorCode = CommonErrorCode.RESOURCE_NOT_FOUND;
        log.warn("요청한 리소스를 찾을 수 없습니다: uri={}, message={}", request.getRequestURI(), ex.getMessage());
        ProblemDetail problemDetail =
                problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), request.getRequestURI());
        return toProblemResponse(errorCode, problemDetail);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLockingFailure(
            ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        CommonErrorCode errorCode = CommonErrorCode.CONFLICT;
        log.warn(
                "낙관적 락 충돌이 발생했습니다: code={}, uri={}, message={}",
                errorCode.getCode(),
                request.getRequestURI(),
                ex.getMessage());
        ProblemDetail problemDetail =
                problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), request.getRequestURI());
        return toProblemResponse(errorCode, problemDetail);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        CommonErrorCode errorCode = CommonErrorCode.METHOD_NOT_ALLOWED;
        log.warn("지원하지 않는 HTTP 메서드 요청입니다: uri={}, message={}", request.getRequestURI(), ex.getMessage());
        ProblemDetail problemDetail =
                problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), request.getRequestURI());
        return toProblemResponse(errorCode.getStatus(), ex.getHeaders(), problemDetail);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnhandledException(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse) {
            return handleErrorResponse(errorResponse, ex, request);
        }
        CommonErrorCode errorCode = CommonErrorCode.INTERNAL_ERROR;
        log.error("처리되지 않은 예외가 발생했습니다: uri={}", request.getRequestURI(), ex);
        // 내부 예외 메시지나 스택 트레이스가 클라이언트에 노출되는 것을 방지하기 위해 고정 기본 메시지만 사용합니다.
        ProblemDetail problemDetail =
                problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), request.getRequestURI());
        return toProblemResponse(errorCode, problemDetail);
    }

    private ResponseEntity<ProblemDetail> handleErrorResponse(
            ErrorResponse errorResponse, Exception ex, HttpServletRequest request) {
        HttpStatusCode status = errorResponse.getStatusCode();
        HttpHeaders headers = errorResponse.getHeaders();
        CommonErrorCode mappedCode = resolveCommonErrorCode(status);
        String code = mappedCode != null ? mappedCode.getCode() : "COMMON_HTTP_" + status.value();

        if (status.is5xxServerError()) {
            log.error(
                    "표준 HTTP 서버 오류가 발생했습니다: status={}, code={}, uri={}",
                    status.value(),
                    code,
                    request.getRequestURI(),
                    ex);
        } else {
            log.warn(
                    "표준 HTTP 요청 오류가 발생했습니다: status={}, code={}, uri={}, message={}",
                    status.value(),
                    code,
                    request.getRequestURI(),
                    ex.getMessage());
        }

        // 클라이언트가 수용할 수 없는 응답 미디어 타입(406)에서는 ProblemDetail 직렬화 재실패를 막기 위해 헤더와 상태만 반환합니다.
        if (ex instanceof HttpMediaTypeNotAcceptableException) {
            return ResponseEntity.status(status).headers(headers).build();
        }

        String detail = resolveErrorResponseDetail(status, mappedCode, errorResponse);
        ProblemDetail problemDetail = problemDetailFactory.create(ProblemDetailSpec.builder()
                .status(status)
                .code(code)
                .detail(detail)
                .instance(request.getRequestURI())
                .build());
        return toProblemResponse(status, headers, problemDetail);
    }

    private CommonErrorCode resolveCommonErrorCode(HttpStatusCode status) {
        HttpStatus resolved = HttpStatus.resolve(status.value());
        if (resolved == null) {
            return null;
        }
        return switch (resolved) {
            case BAD_REQUEST -> CommonErrorCode.INVALID_INPUT;
            case NOT_FOUND -> CommonErrorCode.RESOURCE_NOT_FOUND;
            case METHOD_NOT_ALLOWED -> CommonErrorCode.METHOD_NOT_ALLOWED;
            case NOT_ACCEPTABLE -> CommonErrorCode.NOT_ACCEPTABLE;
            case CONFLICT -> CommonErrorCode.CONFLICT;
            case UNSUPPORTED_MEDIA_TYPE -> CommonErrorCode.UNSUPPORTED_MEDIA_TYPE;
            case INTERNAL_SERVER_ERROR -> CommonErrorCode.INTERNAL_ERROR;
            default -> null;
        };
    }

    private String resolveErrorResponseDetail(
            HttpStatusCode status, CommonErrorCode mappedCode, ErrorResponse errorResponse) {
        if (status.is5xxServerError()) {
            return mappedCode != null
                    ? mappedCode.getDefaultMessage()
                    : CommonErrorCode.INTERNAL_ERROR.getDefaultMessage();
        }
        if (mappedCode != null) {
            return mappedCode.getDefaultMessage();
        }
        return errorResponse.getBody().getDetail();
    }

    private FieldErrorDetail toFieldErrorDetail(FieldError fieldError) {
        return new FieldErrorDetail(fieldError.getField(), resolveReason(fieldError.getDefaultMessage()));
    }

    private FieldErrorDetail toFieldErrorDetail(ConstraintViolation<?> violation) {
        return new FieldErrorDetail(extractFieldName(violation), resolveReason(violation.getMessage()));
    }

    private FieldErrorDetail toFieldErrorDetail(ParameterValidationResult result, MessageSourceResolvable error) {
        String fieldName;
        if (error instanceof FieldError fieldError) {
            fieldName = fieldError.getField();
        } else {
            String parameterName = result.getMethodParameter().getParameterName();
            fieldName = (parameterName == null || parameterName.isBlank()) ? "parameter" : parameterName;
        }
        return new FieldErrorDetail(fieldName, resolveReason(error.getDefaultMessage()));
    }

    private String extractFieldName(ConstraintViolation<?> violation) {
        String leafName = null;
        for (Path.Node node : violation.getPropertyPath()) {
            if (node.getName() != null && !node.getName().isBlank()) {
                leafName = node.getName();
            }
        }
        return leafName != null ? leafName : violation.getPropertyPath().toString();
    }

    private String resolveReason(String message) {
        return (message == null || message.isBlank()) ? CommonErrorCode.INVALID_INPUT.getDefaultMessage() : message;
    }

    private ResponseEntity<ProblemDetail> toProblemResponse(ErrorCode errorCode, ProblemDetail problemDetail) {
        return toProblemResponse(errorCode.getStatus(), HttpHeaders.EMPTY, problemDetail);
    }

    private ResponseEntity<ProblemDetail> toProblemResponse(
            HttpStatusCode status, HttpHeaders headers, ProblemDetail problemDetail) {
        return ResponseEntity.status(status)
                .headers(headers)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problemDetail);
    }
}
