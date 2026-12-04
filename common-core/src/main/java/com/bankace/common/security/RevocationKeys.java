package com.bankace.common.security;

public final class RevocationKeys {
    private RevocationKeys() {}

    public static String revokedJti(String jti) {
        return "iam:revoked:" + jti;
    }
}
