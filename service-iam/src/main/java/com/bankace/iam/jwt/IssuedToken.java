package com.bankace.iam.jwt;

import java.time.Instant;

public record IssuedToken(String token, String jti, Instant expiresAt) {}
