package showroomz.global.error.exception;

import io.sentry.Sentry; // Sentry import 추가
import lombok.extern.slf4j.Slf4j;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.DTO.ValidationErrorResponse;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import org.springframework.security.access.AccessDeniedException;

import java.sql.SQLException;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice(basePackages = "showroomz")
public class GlobalExceptionHandler {

    @ExceptionHandler(ContractDocumentRequiredException.class)
    public ResponseEntity<?> handleContractDocumentRequired(ContractDocumentRequiredException e) {
        return ResponseEntity.status(e.getErrorCode().getStatus()).body(java.util.Map.of(
                "code", e.getErrorCode().getCode(), "message", e.getErrorCode().getMessage(), "kind", "REQUIRED"));
    }

    /**
     * 계약 하드 검증 실패(설계서 2-2) — 위반 항목 목록을 함께 내린다.
     * {@link BusinessException} 핸들러보다 먼저 잡히도록 구체 타입으로 선언한다.
     */
    @ExceptionHandler(ContractValidationException.class)
    public ResponseEntity<ContractValidationErrorResponse> handleContractValidationException(
            ContractValidationException e) {
        log.warn("ContractValidationException: {} violations", e.getViolations().size());
        ErrorCode errorCode = e.getErrorCode();
        return ResponseEntity
                .status(errorCode.getStatus())
                .body(new ContractValidationErrorResponse(
                        errorCode.getCode(), errorCode.getMessage(), e.getViolations()));
    }

    /** 상세 값이 붙는 오류(61 설계서 3-2 · 3-4) — {@code code · message} 에 details 키를 더한다. BusinessException 핸들러보다 먼저 잡힌다. */
    @ExceptionHandler(showroomz.global.error.exception.DetailedBusinessException.class)
    public ResponseEntity<?> handleDetailed(showroomz.global.error.exception.DetailedBusinessException e) {
        log.warn("DetailedBusinessException: {}", e.getErrorCode().getCode());
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("code", e.getErrorCode().getCode());
        body.put("message", e.getMessage());
        body.putAll(e.getDetails());
        return ResponseEntity.status(e.getErrorCode().getStatus()).body(body);
    }

    /** 조건 미충족(52 설계서 9-2) — 조건별 남은 건수를 함께 내린다. BusinessException 핸들러보다 먼저 잡힌다. */
    @ExceptionHandler(ConditionUnmetException.class)
    public ResponseEntity<?> handleConditionUnmet(ConditionUnmetException e) {
        log.warn("ConditionUnmetException: {} {}", e.getErrorCode().getCode(), e.getUnmet());
        return ResponseEntity.status(e.getErrorCode().getStatus()).body(java.util.Map.of(
                "code", e.getErrorCode().getCode(), "message", e.getMessage(), "unmet", e.getUnmet()));
    }

    /** 위반 목록을 실은 에러 바디. 기존 ErrorResponse(code·message)에 hardViolations만 더한 모양이다. */
    public record ContractValidationErrorResponse(
            String code,
            String message,
            java.util.List<showroomz.domain.contract.type.ContractViolation> hardViolations) {
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBadRequestException(BusinessException e) {
        // 비즈니스 로직 예외(400 등)는 보통 Sentry에 보낼 필요 없음 (로그만 남김)
        log.warn("BusinessException: {}", e.getMessage());
        ErrorCode errorCode = e.getErrorCode();

        // 커스텀 메시지가 있으면 사용, 없으면 ErrorCode의 기본 메시지 사용
        String message = e.getMessage() != null && !e.getMessage().equals(errorCode.getMessage()) 
                ? e.getMessage() 
                : errorCode.getMessage();

        return ResponseEntity
                .status(errorCode.getStatus())
                .body(new ErrorResponse(errorCode.getCode(), message));
    }

    /** JSON 역직렬화 실패 시 (예: 잘못된 enum 값) 400 + BusinessException과 동일한 ErrorResponse 반환 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleHttpMessageNotReadableException(HttpMessageNotReadableException e) {
        Throwable cause = e.getCause();
        if (cause instanceof InvalidFormatException invalidFormat) {
            Class<?> targetType = invalidFormat.getTargetType();
            if (targetType != null && targetType.getSimpleName().equals("CsCategory")) {
                log.warn("Invalid type: {}", invalidFormat.getValue());
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(new ErrorResponse(ErrorCode.INVALID_INPUT_VALUE.getCode(),
                                ErrorCode.INVALID_INPUT_VALUE.getMessage()));
            }
        }
        log.warn("HttpMessageNotReadableException: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(ErrorCode.INVALID_INPUT_VALUE.getCode(),
                        ErrorCode.INVALID_INPUT_VALUE.getMessage()));
    }

    /**
     * 쿼리·경로 파라미터 변환 실패 시 (예: ?tab=DRAFT, /documents/CONTRACT처럼 없는 enum 값) 400.
     * 클라이언트가 만든 오류이므로 Sentry로 보내지 않는다 — 처리하지 않으면 아래 500 핸들러로 떨어진다.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException e) {
        log.warn("MethodArgumentTypeMismatchException: {}={}", e.getName(), e.getValue());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(ErrorCode.INVALID_INPUT_VALUE.getCode(),
                        ErrorCode.INVALID_INPUT_VALUE.getMessage()));
    }

    /**
     * 목록 본문({@code @Valid @RequestBody List<X>})·파라미터 제약 검증 실패 — Spring 6.1부터 요소 검증은
     * {@code MethodArgumentNotValidException}이 아니라 이 예외로 온다(예: 장바구니 일괄 담기의 공구 누락).
     * 클라이언트 입력 오류이므로 400이고, 처리하지 않으면 아래 500 핸들러로 떨어진다.
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleHandlerMethodValidationException(HandlerMethodValidationException e) {
        String message = e.getAllErrors().stream()
                .map(MessageSourceResolvable::getDefaultMessage)
                .filter(Objects::nonNull)
                .filter(text -> !text.isBlank())
                .findFirst()
                .orElse(ErrorCode.INVALID_INPUT_VALUE.getMessage());
        log.warn("HandlerMethodValidationException: {}", message);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(ErrorCode.INVALID_INPUT_VALUE.getCode(), message));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
        // RegisterRequest, AdminSignUpRequest의 경우 ValidationErrorResponse 반환
        String requestType = e.getParameter().getParameterType().getSimpleName();
        if ("RegisterRequest".equals(requestType) || "AdminSignUpRequest".equals(requestType)) {
            var fieldErrors = e.getBindingResult().getFieldErrors().stream()
                    .map(error -> new ValidationErrorResponse.FieldError(
                            error.getField(),
                            error.getDefaultMessage()))
                    .collect(Collectors.toList());
            
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ValidationErrorResponse(ErrorCode.INVALID_INPUT_VALUE.getCode(), 
                            ErrorCode.INVALID_INPUT_VALUE.getMessage(), fieldErrors));
        }
        
        // 다른 경우 기본 ErrorResponse 반환
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getDefaultMessage())
                .orElse("입력값 검증에 실패했습니다.");
        
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ErrorResponse(ErrorCode.INVALID_INPUT_VALUE.getCode(), 
                        message.isEmpty() ? ErrorCode.INVALID_INPUT_VALUE.getMessage() : message));
    }

    @ExceptionHandler({JpaSystemException.class, DataAccessException.class})
    public ResponseEntity<ErrorResponse> handleDataAccessException(Exception e) {
        // 1. Sentry에 예외 전송 (데이터베이스 오류는 중요하므로 Sentry에 보고)
        Sentry.captureException(e);
        
        // 2. 서버 로그에도 남기기
        log.error("데이터베이스 오류 발생", e);
        
        // SQLException의 원인 메시지 확인
        Throwable rootCause = e.getCause();
        if (rootCause != null && rootCause.getCause() instanceof SQLException) {
            SQLException sqlException = (SQLException) rootCause.getCause();
            String sqlMessage = sqlException.getMessage();
            
            // 사용자 친화적인 메시지로 변환
            if (sqlMessage != null && sqlMessage.contains("doesn't have a default value")) {
                return ResponseEntity
                        .status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(new ErrorResponse(
                                ErrorCode.INTERNAL_SERVER_ERROR.getCode(),
                                "데이터 저장 중 오류가 발생했습니다. 관리자에게 문의해주세요."));
            }
        }
        
        // 기타 데이터베이스 오류
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse(
                        ErrorCode.INTERNAL_SERVER_ERROR.getCode(),
                        "데이터베이스 오류가 발생했습니다. 잠시 후 다시 시도해주세요."));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDeniedException(AccessDeniedException e) {
        log.warn("접근 권한 없음: {}", e.getMessage());
        
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse(
                        ErrorCode.FORBIDDEN.getCode(),
                        ErrorCode.FORBIDDEN.getMessage()));
    }

    // 봇이 발생시키는 존재하지 않는 리소스 요청 예외 - Sentry에 전송하지 않음
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFoundException(NoResourceFoundException e) {
        // 봇의 스캔 활동으로 인한 예외이므로 Sentry에 전송하지 않고 로그만 남김
        log.debug("NoResourceFoundException: {} - Sentry 전송하지 않음", e.getMessage());
        
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(
                        ErrorCode.NOT_FOUND.getCode(),
                        "Resource not found"));
    }

    // 봇이 발생시키는 예외 - Sentry에 전송하지 않음
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ErrorResponse> handleHttpMediaTypeNotAcceptableException(HttpMediaTypeNotAcceptableException e) {
        // 봇 요청으로 인한 예외이므로 Sentry에 전송하지 않고 로그만 남김
        log.debug("HttpMediaTypeNotAcceptableException: {} - Sentry 전송하지 않음", e.getMessage());
        
        return ResponseEntity
                .status(HttpStatus.NOT_ACCEPTABLE)
                .body(new ErrorResponse(
                        ErrorCode.INTERNAL_SERVER_ERROR.getCode(),
                        "Not acceptable representation"));
    }

    // 봇이 발생시키는 예외 - Sentry에 전송하지 않음
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleHttpRequestMethodNotSupportedException(HttpRequestMethodNotSupportedException e) {
        // 봇 요청으로 인한 예외이므로 Sentry에 전송하지 않고 로그만 남김
        log.debug("HttpRequestMethodNotSupportedException: {} - Sentry 전송하지 않음", e.getMessage());
        
        return ResponseEntity
                .status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(new ErrorResponse(
                        ErrorCode.INTERNAL_SERVER_ERROR.getCode(),
                        "Request method not supported"));
    }

    // ★ [수정 완료] 예상치 못한 시스템 예외 (500 에러) 처리 부분
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception e) {
        
        // 1. Sentry에 예외 전송 (이 한 줄이 핵심입니다!)
        Sentry.captureException(e);
        
        // 2. 서버 로그에도 남기기
        log.error("Unhandled Exception 발생: ", e);

        // 3. 클라이언트 응답
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse(
                        ErrorCode.INTERNAL_SERVER_ERROR.getCode(),
                        ErrorCode.INTERNAL_SERVER_ERROR.getMessage()));
    }
}
