package com.bankace.iam.application.port;

import java.time.Instant;

/** 签发的 access token。 */
public record IssuedToken(String token, String jti, Instant expiresAt) {}
