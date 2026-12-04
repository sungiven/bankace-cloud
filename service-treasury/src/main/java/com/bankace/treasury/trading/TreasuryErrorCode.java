package com.bankace.treasury.trading;

import com.bankace.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum TreasuryErrorCode implements ErrorCode {
    PRE_TRADE_BLOCKED("TRE-4221", 422),
    WARNINGS_NOT_ACKNOWLEDGED("TRE-4222", 422),
    DEVIATION_REASON_REQUIRED("TRE-4223", 422),
    MAKER_CHECKER_VIOLATION("TRE-4031", 403),
    DEAL_NOT_PENDING("TRE-4091", 409),
    DEAL_NOT_FOUND("TRE-4041", 404),
    UNKNOWN_REFERENCE("TRE-4001", 400);

    private final String code;
    private final int status;

    TreasuryErrorCode(String code, int status) {
        this.code = code;
        this.status = status;
    }

    @Override public String code() { return code; }
    @Override public HttpStatus status() { return HttpStatus.valueOf(status); }
}
