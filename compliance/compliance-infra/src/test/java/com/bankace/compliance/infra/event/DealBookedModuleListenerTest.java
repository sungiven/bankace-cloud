package com.bankace.compliance.infra.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DealBookedModuleListenerTest {

    @Test
    void backoffStartsAtOneSecondDoublesAndCapsAtTen() {
        var l = new DealBookedModuleListener(env -> { }, null, 5, Duration.ofSeconds(1), Duration.ofSeconds(10));
        assertThat(IntStream.rangeClosed(1, 6).mapToObj(l::backoff))
                .containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4),
                        Duration.ofSeconds(8), Duration.ofSeconds(10), Duration.ofSeconds(10));
    }

    @Test
    void maxAttemptsMustBePositive() {
        assertThatThrownBy(() -> new DealBookedModuleListener(env -> { }, null, 0, Duration.ofSeconds(1),
                Duration.ofSeconds(10))).isInstanceOf(IllegalArgumentException.class);
    }
}
