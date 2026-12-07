package com.bankace.compliance;

import com.bankace.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ComplianceErrorCode implements ErrorCode {
    INVALID_RULE_PARAMS("CMP-4001", 400),
    NOT_ASSIGNEE("CMP-4031", 403),
    ALERT_NOT_FOUND("CMP-4041", 404),
    RULE_NOT_FOUND("CMP-4042", 404),
    ALERT_STATE_CONFLICT("CMP-4091", 409);

    private final String code;
    private final int status;

    ComplianceErrorCode(String code, int status) {
        this.code = code;
        this.status = status;
    }

    @Override public String code() { return code; }
    @Override public HttpStatus status() { return HttpStatus.valueOf(status); }
}
