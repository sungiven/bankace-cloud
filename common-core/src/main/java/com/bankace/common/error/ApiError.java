package com.bankace.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.MDC;

/** 统一错误体 {code, message, details, traceId}。 */
public record ApiError(String code, String message, @JsonInclude(JsonInclude.Include.ALWAYS) Object details, String traceId) {

    public static ApiError of(ErrorCode code, String message, Object details, String headerRequestId) {
        return of(code.code(), message, details, headerRequestId);
    }

    public static ApiError of(String code, String message, Object details, String headerRequestId) {
        String mdc = MDC.get("requestId");
        return new ApiError(code, message, details, mdc != null ? mdc : headerRequestId);
    }
}
