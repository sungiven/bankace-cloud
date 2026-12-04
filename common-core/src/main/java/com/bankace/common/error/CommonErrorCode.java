package com.bankace.common.error;

import org.springframework.http.HttpStatus;

public enum CommonErrorCode implements ErrorCode {
    VALIDATION("COM-4000", HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED("COM-4010", HttpStatus.UNAUTHORIZED),
    FORBIDDEN("COM-4030", HttpStatus.FORBIDDEN),
    NOT_FOUND("COM-4040", HttpStatus.NOT_FOUND),
    CONFLICT("COM-4090", HttpStatus.CONFLICT),
    BUSINESS_RULE("COM-4220", HttpStatus.UNPROCESSABLE_ENTITY),
    UNAVAILABLE("COM-5030", HttpStatus.SERVICE_UNAVAILABLE),
    INTERNAL("COM-5000", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String code;
    private final HttpStatus status;

    CommonErrorCode(String code, HttpStatus status) {
        this.code = code;
        this.status = status;
    }

    @Override public String code() { return code; }

    @Override public HttpStatus status() { return status; }
}
