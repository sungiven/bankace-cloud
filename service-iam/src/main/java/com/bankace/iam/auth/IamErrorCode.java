package com.bankace.iam.auth;

import com.bankace.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum IamErrorCode implements ErrorCode {
    BAD_CREDENTIALS("IAM-1001", HttpStatus.UNAUTHORIZED),
    USER_DISABLED("IAM-1002", HttpStatus.FORBIDDEN),
    ACCOUNT_LOCKED("IAM-1003", HttpStatus.LOCKED),
    INVALID_REFRESH_TOKEN("IAM-1004", HttpStatus.UNAUTHORIZED);

    private final String code;
    private final HttpStatus status;

    IamErrorCode(String code, HttpStatus status) {
        this.code = code;
        this.status = status;
    }

    @Override public String code() { return code; }

    @Override public HttpStatus status() { return status; }
}
