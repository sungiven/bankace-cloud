package com.bankace.compliance.infra.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.bankace.compliance.AbstractComplianceIT;
import com.bankace.compliance.application.IngestDealUseCase;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealBookedEnvelope;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealSide;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 单体形态的进程内投递（Modulith JDBC 登记表为测试依赖，platform schema 由 {@code classpath:db/platform} 迁移）：
 * 成交信封在发布方事务提交后异步交给 {@code IngestDealUseCase}；失败语义与微服务对齐。
 */
class InProcessDeliveryIT extends AbstractComplianceIT {
    /** 记录重试等待而不真等（默认退避 1s 起翻倍、封顶 10s）。 */
    static final List<Duration> SLEEPS = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class RecordingSleeperConfig {
        @Bean
        @Primary
        RetrySleeper recordingSleeper() {
            return SLEEPS::add;
        }
    }

    @Autowired ApplicationEventPublisher events;
    @Autowired PlatformTransactionManager txm;
    @Autowired JdbcTemplate jdbc;
    @Autowired IncompleteEventPublications incomplete;
    @MockitoSpyBean IngestDealUseCase ingest;

    static DealBookedEnvelope envelope(String dealNo, String counterparty) {
        DealBooked d = new DealBooked(dealNo, "SPOT", DealSide.BUY, "EUR/USD", new BigDecimal("1000"),
                new BigDecimal("1.0850"), new BigDecimal("1085"), new BigDecimal("0.10"), new BigDecimal("1085"),
                counterparty, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9), "FX-BOOK", null,
                "U-maker", "U-checker", Instant.parse("2026-12-07T06:00:00Z"), 4, "MT300-" + dealNo);
        return new DealBookedEnvelope(UUID.randomUUID(), DealEventTypes.BOOKED, 1, "Deal", dealNo, Instant.now(),
                "service-treasury", "inproc-trace", d);
    }

    static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    void publishInTx(Object event) {
        new TransactionTemplate(txm).executeWithoutResult(s -> events.publishEvent(event));
    }

    void publishInTxThenRollback(Object event) {
        new TransactionTemplate(txm).executeWithoutResult(s -> {
            events.publishEvent(event);
            s.setRollbackOnly();
        });
    }

    int monitoredTxnCount(String dealNo) {
        return jdbc.queryForObject("SELECT count(*) FROM compliance.monitored_txn WHERE source_ref = ?",
                Integer.class, dealNo);
    }

    int deadLetters(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM compliance.dead_letter_event WHERE event_id = ?",
                Integer.class, eventId);
    }

    int incompletePublications(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM platform.event_publication WHERE completion_date IS NULL "
                + "AND serialized_event LIKE ?", Integer.class, "%" + eventId + "%");
    }

    /** 只重投本用例的发布（共享库中其它用例可能留有未完成发布）。 */
    static boolean isThis(EventPublication p, DealBookedEnvelope env) {
        return p.getEvent() instanceof DealBookedEnvelope e && e.eventId().equals(env.eventId());
    }

    long ingestCalls() {
        return mockingDetails(ingest).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("ingest")).count();
    }

    @Test
    void deliversAfterCommitAndIsIdempotent() {
        String dealNo = unique("INPROC");
        DealBookedEnvelope env = envelope(dealNo, unique("CP"));
        publishInTx(env);
        // 同一 eventId 再发一次（重投语义）。注意：Modulith 1.4 按"事件 equals + 监听者"跟踪进行中的发布，
        // 两个 equals 的 record 并发投递会互相覆盖完成标记，故第二份用不同 occurredAt（eventId 相同）。
        publishInTx(new DealBookedEnvelope(env.eventId(), env.eventType(), env.eventVersion(), env.aggregateType(),
                env.aggregateId(), env.occurredAt().plusMillis(1), env.producer(), env.traceId(), env.payload()));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(monitoredTxnCount(dealNo)).isEqualTo(1);
            assertThat(incompletePublications(env.eventId())).isZero();
        });
        assertThat(jdbc.queryForObject("SELECT event_id FROM compliance.monitored_txn WHERE source_ref = ?",
                String.class, dealNo)).isEqualTo(env.eventId().toString());
        // 去重必须由 processed_event 完成：两次投递都到达用例、都正常返回（无重试、无死信）。
        // 若去重失效，第二次会撞 source_ref 唯一约束 → 重试 → 死信，以下断言即失败。
        assertThat(ingestCalls()).isEqualTo(2);
        assertThat(deadLetters(env.eventId())).isZero();
    }

    @Test
    void invalidPayloadGoesToDeadLetterTable() {
        DealBookedEnvelope env = envelope(unique("INVALID"), null); // counterpartyCode 缺失 → InvalidEventException
        publishInTx(env);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(deadLetters(env.eventId())).isEqualTo(1));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(incompletePublications(env.eventId())).isZero());
        var row = jdbc.queryForMap("SELECT consumer, payload->>'eventType' AS type, payload->>'aggregateId' AS agg, "
                + "error FROM compliance.dead_letter_event WHERE event_id = ?", env.eventId());
        assertThat(row.get("consumer")).isEqualTo(IngestDealUseCase.CONSUMER);
        assertThat(row.get("type")).isEqualTo("DealBooked");
        assertThat(row.get("agg")).isEqualTo(env.aggregateId());
        assertThat((String) row.get("error")).contains("counterpartyCode");
    }

    @Test
    void infraFailureKeepsPublicationIncompleteThenRecovers() {
        String dealNo = unique("INFRA");
        DealBookedEnvelope env = envelope(dealNo, unique("CP"));
        doThrow(new DataAccessResourceFailureException("db down"))
                .doThrow(new DataAccessResourceFailureException("db still down"))
                .doCallRealMethod()
                .when(ingest).ingest(any());

        publishInTx(env);
        await().atMost(Duration.ofSeconds(10)).until(() -> ingestCalls() >= 1);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(incompletePublications(env.eventId())).isEqualTo(1));
        assertThat(monitoredTxnCount(dealNo)).isZero();

        incomplete.resubmitIncompletePublications(p -> isThis(p, env)); // 第 2 次调用：仍失败
        await().atMost(Duration.ofSeconds(10)).until(() -> ingestCalls() >= 2);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(incompletePublications(env.eventId())).isEqualTo(1));
        incomplete.resubmitIncompletePublications(p -> isThis(p, env)); // 第 3 次调用：恢复

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(monitoredTxnCount(dealNo)).isEqualTo(1);
            assertThat(incompletePublications(env.eventId())).isZero();
        });
        assertThat(deadLetters(env.eventId())).isZero();
        verify(ingest, atLeast(3)).ingest(any());
    }

    @Test
    void businessFailureIsRetriedThenDeadLettered() {
        DealBookedEnvelope env = envelope(unique("BIZ"), unique("CP"));
        SLEEPS.clear();
        doThrow(new IllegalStateException("unexpected business failure")).when(ingest).ingest(any());

        publishInTx(env);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(deadLetters(env.eventId())).isEqualTo(1));
        assertThat(ingestCalls()).isEqualTo(5); // bankace.compliance.in-process.max-attempts 默认 5
        // 5 次尝试之间 4 次等待，按默认退避 1s 起翻倍（封顶 10s 未触及）；经注入的 RetrySleeper，不真等
        assertThat(SLEEPS).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4),
                Duration.ofSeconds(8));
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(incompletePublications(env.eventId())).isZero());
        doCallRealMethod().when(ingest).ingest(any());
    }

    @Test
    void rolledBackPublisherTxDeliversNothing() {
        String dealNo = unique("ROLLBACK");
        DealBookedEnvelope env = envelope(dealNo, unique("CP"));
        publishInTxThenRollback(env);
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3))
                .untilAsserted(() -> assertThat(monitoredTxnCount(dealNo)).isZero());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM platform.event_publication WHERE serialized_event LIKE ?",
                Integer.class, "%" + env.eventId() + "%")).isZero();
    }
}
