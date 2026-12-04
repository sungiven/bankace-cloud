package com.bankace.common.error;

import org.springframework.http.HttpStatus;

public interface ErrorCode {
    String code();

    HttpStatus status();
}
