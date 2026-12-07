package com.bankace.common.error;

import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 统一错误体。继承 ResponseEntityExceptionHandler 以覆盖 Spring MVC 标准异常（404/405/415/400 等，保留其真实状态码），
 * 再叠加业务异常、校验异常、权限异常与兜底 500。
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiError> business(BusinessException e, WebRequest req) {
        return respond(e.getCode().code(), HttpStatus.valueOf(e.getCode().httpStatus()), e.getMessage(), e.getDetails(), req);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> denied(AccessDeniedException e, WebRequest req) {
        return respond(CommonErrorCode.FORBIDDEN, "无权限", null, req);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> constraint(ConstraintViolationException e, WebRequest req) {
        List<String> details = e.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage()).toList();
        return respond(CommonErrorCode.VALIDATION, "请求参数校验失败", details, req);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiError> bind(BindException e, WebRequest req) {
        return respond(CommonErrorCode.VALIDATION, "请求参数校验失败", fieldErrors(e), req);
    }

    /**
     * 并发冲突 → 409：乐观锁失败（含 JPA 的 ObjectOptimisticLockingFailureException）、
     * 悲观锁失败/锁等待超时（PessimisticLockingFailureException，含 CannotAcquireLockException）。
     */
    @ExceptionHandler({OptimisticLockingFailureException.class, PessimisticLockingFailureException.class})
    public ResponseEntity<ApiError> lockConflict(RuntimeException e, WebRequest req) {
        log.warn("并发冲突: {}", e.toString());
        return respond(CommonErrorCode.CONFLICT, "数据正被并发修改，请稍后重试", null, req);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> other(Exception e, WebRequest req) {
        log.error("未处理异常", e);
        return respond(CommonErrorCode.INTERNAL, "内部错误", null, req);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return body(CommonErrorCode.VALIDATION.code(), HttpStatus.BAD_REQUEST, "请求参数校验失败", fieldErrors(ex), request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<String> details = ex.getAllErrors().stream().map(e -> e.getDefaultMessage()).toList();
        return body(CommonErrorCode.VALIDATION.code(), HttpStatus.BAD_REQUEST, "请求参数校验失败", details, request);
    }

    /** Spring MVC 标准异常（404/405/415/400 等）统一出口：保留真实状态码，输出 ApiError。 */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        int s = statusCode.value();
        String code = s == 400 ? CommonErrorCode.VALIDATION.code()
                : s == 404 ? CommonErrorCode.NOT_FOUND.code()
                : "COM-" + s * 10; // 405 -> COM-4050, 415 -> COM-4150
        String message = body instanceof org.springframework.http.ProblemDetail pd && pd.getDetail() != null
                ? pd.getDetail() : HttpStatus.valueOf(s).getReasonPhrase();
        if (s >= 500) log.error("框架异常", ex);
        return body(code, statusCode, message, null, request, headers);
    }

    private static List<String> fieldErrors(BindException e) {
        return e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage()).toList();
    }

    private ResponseEntity<ApiError> respond(ErrorCode code, String message, Object details, WebRequest req) {
        return respond(code.code(), HttpStatus.valueOf(code.httpStatus()), message, details, req);
    }

    private ResponseEntity<ApiError> respond(String code, HttpStatusCode status, String message, Object details,
            WebRequest req) {
        return ResponseEntity.status(status).body(ApiError.of(code, message, details, req.getHeader("X-Request-Id")));
    }

    private ResponseEntity<Object> body(String code, HttpStatusCode status, String message, Object details,
            WebRequest req) {
        return body(code, status, message, details, req, null);
    }

    private ResponseEntity<Object> body(String code, HttpStatusCode status, String message, Object details,
            WebRequest req, HttpHeaders headers) {
        return ResponseEntity.status(status).headers(headers == null ? new HttpHeaders() : headers)
                .body(ApiError.of(code, message, details, req.getHeader("X-Request-Id")));
    }
}
