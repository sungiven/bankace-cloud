package com.bankace.compliance.infra.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.event.InvalidEventException;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealBookedEnvelope;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealSide;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessResourceFailureException;

class DealBookedModuleListenerTest {
    static final Duration S1 = Duration.ofSeconds(1);
    static final Duration S10 = Duration.ofSeconds(10);

    final List<Duration> sleeps = new ArrayList<>();
    final RetrySleeper recording = sleeps::add;
    final List<String> deadLettered = new ArrayList<>();
    final DeadLetterRecorder recorder = new DeadLetterRecorder(null) {
        @Override
        public void record(String consumer, String envelopeJson, Throwable error) {
            deadLettered.add(consumer + "|" + error.getMessage());
        }
    };

    static DealBookedEnvelope env() {
        DealBooked d = new DealBooked("FX-1", "SPOT", DealSide.BUY, "EUR/USD", BigDecimal.TEN, BigDecimal.ONE,
                BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TEN, "CP", LocalDate.of(2026, 12, 7),
                LocalDate.of(2026, 12, 9), "B", null, "m", "c", Instant.now(), 4, "MT300-FX-1");
        return new DealBookedEnvelope(UUID.randomUUID(), DealEventTypes.BOOKED, 1, "Deal", "FX-1", Instant.now(),
                "service-treasury", null, d);
    }

    @Test
    void backoffStartsAtOneSecondDoublesAndCapsAtTen() {
        var l = new DealBookedModuleListener(env -> { }, recorder, recording, 5, S1, S10);
        assertThat(IntStream.rangeClosed(1, 6).mapToObj(l::backoff))
                .containsExactly(S1, Duration.ofSeconds(2), Duration.ofSeconds(4), Duration.ofSeconds(8), S10, S10);
    }

    @Test
    void businessFailureSleepsWithBackoffBetweenAttemptsThenDeadLetters() {
        AtomicInteger calls = new AtomicInteger();
        var l = new DealBookedModuleListener(env -> {
            calls.incrementAndGet();
            throw new IllegalStateException("boom");
        }, recorder, recording, 7, S1, S10);
        l.on(env());
        assertThat(calls).hasValue(7);
        // 7 次尝试之间 6 次等待：1s,2s,4s,8s 后封顶 10s
        assertThat(sleeps).containsExactly(S1, Duration.ofSeconds(2), Duration.ofSeconds(4), Duration.ofSeconds(8),
                S10, S10);
        assertThat(deadLettered).containsExactly("compliance-monitor|boom");
    }

    @Test
    void defaultFiveAttemptsSleepFourTimes() {
        var l = new DealBookedModuleListener(env -> {
            throw new IllegalStateException("boom");
        }, recorder, recording, 5, S1, S10);
        l.on(env());
        assertThat(sleeps).containsExactly(S1, Duration.ofSeconds(2), Duration.ofSeconds(4), Duration.ofSeconds(8));
        assertThat(deadLettered).hasSize(1);
    }

    @Test
    void invalidEventIsDeadLetteredWithoutRetryOrSleep() {
        AtomicInteger calls = new AtomicInteger();
        var l = new DealBookedModuleListener(env -> {
            calls.incrementAndGet();
            throw new InvalidEventException("bad");
        }, recorder, recording, 5, S1, S10);
        l.on(env());
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
        assertThat(deadLettered).containsExactly("compliance-monitor|bad");
    }

    @Test
    void infraFailureIsRethrownWithoutRetryOrDeadLetter() {
        var l = new DealBookedModuleListener(env -> {
            throw new DataAccessResourceFailureException("db down");
        }, recorder, recording, 5, S1, S10);
        assertThatThrownBy(() -> l.on(env())).isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(sleeps).isEmpty();
        assertThat(deadLettered).isEmpty();
    }

    @Test
    void defaultWorstCaseRetryDelayStaysBelowDefaultResubmitInterval() {
        var l = new DealBookedModuleListener(env -> { }, recorder, recording, 5, S1, S10);
        assertThat(l.worstCaseRetryDelay()).isEqualTo(Duration.ofSeconds(15)).isLessThan(Duration.ofSeconds(30));
        assertThat(new DealBookedModuleListener(env -> { }, recorder, recording, 1, S1, S10).worstCaseRetryDelay())
                .isZero();
    }

    @Test
    void traceIdIsInMdcDuringHandlingAndRestoredAfter() {
        DealBookedEnvelope base = env();
        DealBookedEnvelope traced = new DealBookedEnvelope(base.eventId(), base.eventType(), base.eventVersion(),
                base.aggregateType(), base.aggregateId(), base.occurredAt(), base.producer(), "trace-42",
                base.payload());
        List<String> seen = new ArrayList<>();
        var l = new DealBookedModuleListener(env -> seen.add(MDC.get("requestId")), recorder, recording, 5, S1, S10);
        MDC.put("requestId", "outer");
        try {
            l.on(traced);
            assertThat(seen).containsExactly("trace-42");
            assertThat(MDC.get("requestId")).isEqualTo("outer");
        } finally {
            MDC.remove("requestId");
        }
        var failing = new DealBookedModuleListener(env -> {
            throw new DataAccessResourceFailureException("db down");
        }, recorder, recording, 5, S1, S10);
        assertThatThrownBy(() -> failing.on(traced)).isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void maxAttemptsMustBePositive() {
        assertThatThrownBy(() -> new DealBookedModuleListener(env -> { }, recorder, recording, 0, S1, S10))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
