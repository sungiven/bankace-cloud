package com.bankace.common.security;

public interface RevokedTokenChecker {
    boolean isRevoked(String jti);
}
