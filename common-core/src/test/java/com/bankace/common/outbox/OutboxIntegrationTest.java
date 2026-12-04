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
        properties = {"spring.flyway.locations=classpath:db/common", "bankace.outbox.poll-interval=1h"})
class OutboxIntegrationTest {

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

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM outbox_event");
    }

    private EventEnvelope<Map<String, String>> event() {
        return EventEnvelope.of("DealBooked", "Deal", "FX-2026-1", "service-treasury", Map.of("a", "b"));
    }

    private String status(UUID id) {
        return jdbc.queryForObject("SELECT status FROM outbox_event WHERE id = ?", String.class, id);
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
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_event", Long.class)).isZero();
    }

    @Test
    void relayDeliversPendingRowToKafkaWithKey() throws Exception {
        EventEnvelope<Map<String, String>> ev = event();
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
            EventEnvelope<?> got = EventJson.mapper().readValue(rec.value(), EventEnvelope.class);
            assertThat(got.eventId()).isEqualTo(ev.eventId());
        }
        assertThat(status(ev.eventId())).isEqualTo("SENT");
    }

    @SuppressWarnings("unchecked")
    private OutboxRelay failingRelay(int maxAttempts) {
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.<SendResult<String, String>>failedFuture(new RuntimeException("kafka down")));
        OutboxProperties props = new OutboxProperties();
        props.setMaxAttempts(maxAttempts);
        props.setBackoffBase(Duration.ofMillis(1));
        props.setBackoffMax(Duration.ofMillis(5));
        return new OutboxRelay(jdbc, new TransactionTemplate(txm), kafka, props);
    }

    @Test
    void relayKeepsRowPendingAndBacksOffWhenKafkaFails() {
        EventEnvelope<Map<String, String>> ev = event();
        new TransactionTemplate(txm).executeWithoutResult(s -> publisher.publish("t.test", "k", ev));
        OutboxProperties props = new OutboxProperties(); // 默认退避 1s、maxAttempts 10
        KafkaTemplate<String, String> kafka = mockFailingKafka();
        OutboxRelay r = new OutboxRelay(jdbc, new TransactionTemplate(txm), kafka, props);

        assertThat(r.relayBatch()).isZero();

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT status, attempts, next_attempt_at > now() AS later, last_error FROM outbox_event WHERE id = ?",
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
        assertThat(jdbc.queryForObject("SELECT attempts FROM outbox_event WHERE id = ?", Integer.class,
                ev.eventId())).isEqualTo(2);
    }
}
