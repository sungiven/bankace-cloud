package com.bankace.iam.infra.auth;

import com.bankace.common.error.ErrorCode;

public enum IamErrorCode implements ErrorCode {
    BAD_CREDENTIALS("IAM-1001", 401),
    USER_DISABLED("IAM-1002", 403),
    ACCOUNT_LOCKED("IAM-1003", 423),
    INVALID_REFRESH_TOKEN("IAM-1004", 401);

    private final String code;
    private final int status;

    IamErrorCode(String code, int status) {
        this.code = code;
        this.status = status;
    }

    @Override public String code() { return code; }

    @Override public int httpStatus() { return status; }
}
