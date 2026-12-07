package com.bankace.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.EventJson;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(classes = OutboxIntegrationTest.App.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.flyway.enabled=false",
                "bankace.flyway.modules[0].name=outbox-it",
                "bankace.flyway.modules[0].schema=" + OutboxIntegrationTest.SCHEMA,
                "bankace.flyway.modules[0].locations=classpath:db/kafka/outbox",
                "bankace.outbox.schema=" + OutboxIntegrationTest.SCHEMA,
                "bankace.outbox.poll-interval=1h"})
class OutboxIntegrationTest {

    /** 测试用 outbox schema。 */
    static final String SCHEMA = "outbox_it";

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class App {}

    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16");
    static final KafkaContainer KAFKA = new KafkaContainer(DockerImageName.parse("apache/kafka:4.0.0"));

    static {
        PG.start();
        KAFKA.start();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txm;
    @Autowired OutboxPublisher publisher;
    @Autowired OutboxRelay relay;
    @Autowired javax.sql.DataSource dataSource;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM outbox_it.outbox_event");
    }

    private EventEnvelope<Map<String, String>> event() {
        return EventEnvelope.of("DealBooked", "Deal", "FX-2026-1", "service-treasury", Map.of("a", "b"));
    }

    private String status(UUID id) {
        return jdbc.queryForObject("SELECT status FROM outbox_it.outbox_event WHERE id = ?", String.class, id);
    }

    @Test
    void publishRequiresTransaction() {
        assertThatThrownBy(() -> publisher.publish("t.test", "k", event()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void rolledBackTransactionLeavesNoOutboxRow() {
        TransactionTemplate tx = new TransactionTemplate(txm);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            publisher.publish("t.test", "k", event());
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_it.outbox_event", Long.class)).isZero();
    }

    @Test
    void relayDeliversPendingRowToKafkaWithKey() throws Exception {
        EventEnvelope<Map<String, String>> ev;
        org.slf4j.MDC.put("requestId", "trace-xyz");
        try {
            ev = event();
        } finally {
            org.slf4j.MDC.remove("requestId");
        }
        assertThat(ev.traceId()).isEqualTo("trace-xyz");
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish("t.test", "FX-2026-1", ev));

        assertThat(relay.relayBatch()).isEqualTo(1);

        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "t-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        try (KafkaConsumer<String, String> c = new KafkaConsumer<>(p)) {
            c.subscribe(List.of("t.test"));
            ConsumerRecords<String, String> recs = c.poll(Duration.ofSeconds(15));
            assertThat(recs.count()).isEqualTo(1);
            ConsumerRecord<String, String> rec = recs.iterator().next();
            assertThat(rec.key()).isEqualTo("FX-2026-1");
            assertThat(new String(rec.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8))
                    .isEqualTo("DealBooked");
            assertThat(new String(rec.headers().lastHeader("eventId").value(), StandardCharsets.UTF_8))
                    .isEqualTo(ev.eventId().toString());
            assertThat(new String(rec.headers().lastHeader("traceId").value(), StandardCharsets.UTF_8))
                    .isEqualTo("trace-xyz");
            EventEnvelope<?> got = EventJson.mapper().readValue(rec.value(), EventEnvelope.class);
            assertThat(got.eventId()).isEqualTo(ev.eventId());
        }
        assertThat(status(ev.eventId())).isEqualTo("SENT");
    }

    @SuppressWarnings("unchecked")
    private static OutboxProperties newProps() {
        OutboxProperties props = new OutboxProperties();
        props.setSchema(SCHEMA);
        return props;
    }

    @Test
    void schemaIsRequiredAndValidated() {
        assertThatThrownBy(() -> new OutboxPublisher(jdbc, null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("bankace.outbox.schema");
        assertThatThrownBy(() -> new OutboxPublisher(jdbc, "Bad-Schema")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboxRelay(jdbc, new TransactionTemplate(txm), mockFailingKafka(),
                new OutboxProperties())).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("bankace.outbox.schema");
    }

    private OutboxRelay failingRelay(int maxAttempts) {
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.<SendResult<String, String>>failedFuture(new RuntimeException("kafka down")));
        OutboxProperties props = newProps();
        props.setMaxAttempts(maxAttempts);
        props.setBackoffBase(Duration.ofMillis(1));
        props.setBackoffMax(Duration.ofMillis(5));
        return new OutboxRelay(jdbc, new TransactionTemplate(txm), kafka, props);
    }

    @Test
    void relayKeepsRowPendingAndBacksOffWhenKafkaFails() {
        EventEnvelope<Map<String, String>> ev = event();
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish("t.test", "k", ev));
        OutboxProperties props = newProps(); // 默认退避 1s、maxAttempts 10
        KafkaTemplate<String, String> kafka = mockFailingKafka();
        OutboxRelay r = new OutboxRelay(jdbc, new TransactionTemplate(txm), kafka, props);

        assertThat(r.relayBatch()).isZero();

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT status, attempts, next_attempt_at > now() AS later, last_error FROM outbox_it.outbox_event WHERE id = ?",
                ev.eventId());
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(1);
        assertThat(row.get("later")).isEqualTo(true);
        assertThat((String) row.get("last_error")).contains("kafka down");
    }

    @SuppressWarnings("unchecked")
    private KafkaTemplate<String, String> mockFailingKafka() {
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.<SendResult<String, String>>failedFuture(new RuntimeException("kafka down")));
        return kafka;
    }

    @Test
    void relayMarksFailedAfterMaxAttempts() throws Exception {
        EventEnvelope<Map<String, String>> ev = event();
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish("t.test", "k", ev));
        OutboxRelay r = failingRelay(2);

        assertThat(r.relayBatch()).isZero();
        assertThat(status(ev.eventId())).isEqualTo("PENDING");
        Thread.sleep(50); // 等待退避（<=5ms）到期
        assertThat(r.relayBatch()).isZero();
        assertThat(status(ev.eventId())).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT attempts FROM outbox_it.outbox_event WHERE id = ?", Integer.class,
                ev.eventId())).isEqualTo(2);
    }

    private EventEnvelope<Map<String, String>> event(String type, String key) {
        return EventEnvelope.of(type, "Deal", key, "service-treasury", Map.of("a", "b"));
    }

    private List<String> readEventTypes(String topic, int expected) {
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "t-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        java.util.ArrayList<String> types = new java.util.ArrayList<>();
        try (KafkaConsumer<String, String> c = new KafkaConsumer<>(p)) {
            c.subscribe(List.of(topic));
            long deadline = System.currentTimeMillis() + 20_000;
            while (types.size() < expected && System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> r : c.poll(Duration.ofSeconds(1))) {
                    types.add(new String(r.headers().lastHeader("eventType").value(), StandardCharsets.UTF_8));
                }
            }
        }
        return types;
    }

    @Test
    void sameTransactionPublishOrderIsPreserved() {
        String topic = "t.order." + UUID.randomUUID();
        new TransactionTemplate(txm).executeWithoutResult(s -> {
            publisher.publish(topic, "FX-9", event("DealSubmitted", "FX-9"));
            publisher.publish(topic, "FX-9", event("DealApproved", "FX-9"));
            publisher.publish(topic, "FX-9", event("DealBooked", "FX-9"));
        });
        int total = 0;
        for (int n; (n = relay.relayBatch()) > 0; ) {
            total += n;
        }
        assertThat(total).isEqualTo(3);
        assertThat(readEventTypes(topic, 3)).containsExactly("DealSubmitted", "DealApproved", "DealBooked");
    }

    @Test
    void laterSameKeyRowIsNotSentWhileEarlierRowBacksOff_thenRecovers() {
        String topic = "t.block." + UUID.randomUUID();
        EventEnvelope<Map<String, String>> a = event("DealSubmitted", "FX-7");
        EventEnvelope<Map<String, String>> b = event("DealBooked", "FX-7");
        EventEnvelope<Map<String, String>> other = event("DealSubmitted", "FX-8");
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish(topic, "FX-7", a));
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish(topic, "FX-7", b));
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish(topic, "FX-8", other));

        // A 发送失败 -> 退避到未来
        OutboxRelay failing = new OutboxRelay(jdbc, new TransactionTemplate(txm), mockFailingKafka(),
                newProps());
        assertThat(failing.relayBatch()).isZero();
        assertThat(status(a.eventId())).isEqualTo("PENDING");

        // Kafka 恢复，但 A 仍在退避：B 不得越过 A；不同 key 的 other 可以发送
        assertThat(relay.relayBatch()).isEqualTo(1);
        assertThat(status(b.eventId())).isEqualTo("PENDING");
        assertThat(status(other.eventId())).isEqualTo("SENT");

        // 退避到期后恢复：A 先于 B 投递
        jdbc.update("UPDATE outbox_it.outbox_event SET next_attempt_at = now() WHERE id = ?", a.eventId());
        assertThat(relay.relayBatch()).isEqualTo(1);
        assertThat(status(a.eventId())).isEqualTo("SENT");
        assertThat(status(b.eventId())).isEqualTo("PENDING");
        assertThat(relay.relayBatch()).isEqualTo(1);
        assertThat(status(b.eventId())).isEqualTo("SENT");
        assertThat(readEventTypes(topic, 3)).hasSize(3).containsSubsequence("DealSubmitted", "DealBooked");
    }

    @Test
    void failedRowBlocksLaterSameKeyRows() {
        String topic = "t.failed." + UUID.randomUUID();
        EventEnvelope<Map<String, String>> a = event("DealSubmitted", "FX-6");
        EventEnvelope<Map<String, String>> b = event("DealBooked", "FX-6");
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish(topic, "FX-6", a));
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish(topic, "FX-6", b));

        assertThat(failingRelay(1).relayBatch()).isZero();
        assertThat(status(a.eventId())).isEqualTo("FAILED");

        assertThat(relay.relayBatch()).isZero();
        assertThat(status(b.eventId())).isEqualTo("PENDING");

        // 运维恢复后按序投递
        jdbc.update("UPDATE outbox_it.outbox_event SET status='PENDING', attempts=0, next_attempt_at=now() WHERE id = ?",
                a.eventId());
        assertThat(relay.relayBatch()).isEqualTo(1);
        assertThat(relay.relayBatch()).isEqualTo(1);
        assertThat(readEventTypes(topic, 2)).containsExactly("DealSubmitted", "DealBooked");
    }

    @Test
    void relayReturnsZeroWhileAnotherInstanceHoldsAdvisoryLock() throws Exception {
        EventEnvelope<Map<String, String>> ev = event("DealBooked", "FX-5");
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish("t.lock", "FX-5", ev));

        try (java.sql.Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try (java.sql.PreparedStatement ps = c.prepareStatement("SELECT pg_try_advisory_xact_lock(?)")) {
                ps.setLong(1, OutboxRelay.ADVISORY_LOCK_KEY);
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    assertThat(rs.getBoolean(1)).isTrue();
                }
            }
            assertThat(relay.relayBatch()).isZero();
            assertThat(status(ev.eventId())).isEqualTo("PENDING");
            c.rollback();
        }
        assertThat(relay.relayBatch()).isEqualTo(1);
        assertThat(status(ev.eventId())).isEqualTo("SENT");
    }
}
