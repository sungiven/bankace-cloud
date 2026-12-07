package com.bankace.iam.application.port;

import java.time.Duration;

/** 出站端口：access token 吊销登记（按 jti）。 */
public interface RevocationRegistry {
    void revoke(String jti, Duration ttl);
}
