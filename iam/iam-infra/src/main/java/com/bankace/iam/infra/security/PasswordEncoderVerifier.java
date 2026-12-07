package com.bankace.iam.infra.security;

import com.bankace.iam.application.port.PasswordVerifier;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** 基于 Spring Security {@link PasswordEncoder}（BCrypt）的密码校验。 */
@Component
public class PasswordEncoderVerifier implements PasswordVerifier {
    private final PasswordEncoder encoder;
    private final String dummyHash;

    public PasswordEncoderVerifier(PasswordEncoder encoder) {
        this.encoder = encoder;
        this.dummyHash = encoder.encode("dummy-password-for-timing-equalization");
    }

    @Override
    public boolean matches(String rawPassword, String passwordHash) {
        return encoder.matches(rawPassword, passwordHash);
    }

    @Override
    public void matchDummy(String rawPassword) {
        encoder.matches(rawPassword, dummyHash);
    }
}
