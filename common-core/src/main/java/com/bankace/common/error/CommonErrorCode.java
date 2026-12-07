package com.bankace.common.error;

public enum CommonErrorCode implements ErrorCode {
    VALIDATION("COM-4000", 400),
    UNAUTHENTICATED("COM-4010", 401),
    FORBIDDEN("COM-4030", 403),
    NOT_FOUND("COM-4040", 404),
    CONFLICT("COM-4090", 409),
    BUSINESS_RULE("COM-4220", 422),
    UNAVAILABLE("COM-5030", 503),
    INTERNAL("COM-5000", 500);

    private final String code;
    private final int status;

    CommonErrorCode(String code, int status) {
        this.code = code;
        this.status = status;
    }

    @Override public String code() { return code; }

    @Override public int httpStatus() { return status; }
}
