package com.bankace.iam.infra.jwt;

import java.time.Instant;

public record IssuedToken(String token, String jti, Instant expiresAt) {}
