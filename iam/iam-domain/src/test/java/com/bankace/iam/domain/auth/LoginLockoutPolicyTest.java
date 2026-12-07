package com.bankace.iam.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class LoginLockoutPolicyTest {
    private final LoginLockoutPolicy policy = LoginLockoutPolicy.DEFAULT;

    @Test
    void defaultsAreFiveAttemptsInFifteenMinutesAndFifteenMinuteLock() {
        assertThat(policy.maxAttempts()).isEqualTo(5);
        assertThat(policy.window()).isEqualTo(Duration.ofMinutes(15));
        assertThat(policy.lockDuration()).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void firstFiveAttemptsArePermittedSixthIsLocked() {
        for (int n = 1; n <= 5; n++) {
            assertThat(policy.permits(n)).as("attempt %d", n).isTrue();
        }
        assertThat(policy.permits(6)).isFalse();
        assertThat(policy.permits(100)).isFalse();
    }

    @Test
    void firstAttemptOpensWindow() {
        assertThat(policy.expiryAfter(1)).contains(Duration.ofMinutes(15));
    }

    @Test
    void lockingAttemptResetsExpiryToFullLockDuration() {
        LoginLockoutPolicy p = new LoginLockoutPolicy(5, Duration.ofMinutes(15), Duration.ofMinutes(30));
        assertThat(p.expiryAfter(5)).contains(Duration.ofMinutes(30));
    }

    @Test
    void otherAttemptsKeepExistingExpiry() {
        assertThat(policy.expiryAfter(2)).isEmpty();
        assertThat(policy.expiryAfter(4)).isEmpty();
        // 锁定期间的后续尝试不延长锁定
        assertThat(policy.expiryAfter(6)).isEmpty();
        assertThat(policy.expiryAfter(20)).isEmpty();
    }
}
