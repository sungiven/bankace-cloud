package com.bankace.common.outbox;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 轮询 Relay。每批在单个事务内 SELECT ... FOR UPDATE SKIP LOCKED + 状态更新，
 * 多实例并发运行时同一行不会被两个实例同时发送。
 * 语义为至少一次投递：Kafka 发送成功后若事务提交失败，该行会被重发，消费方须幂等。
 */
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private record Row(UUID id, String topic, String key, String eventType, String payload, int attempts) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final KafkaTemplate<String, String> kafka;
    private final OutboxProperties props;

    public OutboxRelay(JdbcTemplate jdbc, TransactionTemplate tx, KafkaTemplate<String, String> kafka,
                       OutboxProperties props) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.kafka = kafka;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${bankace.outbox.poll-interval:500ms}")
    public void poll() {
        try {
            relayBatch();
        } catch (RuntimeException e) {
            log.warn("Outbox relay 本轮失败，下轮重试: {}", e.toString());
        }
    }

    /** @return 本批成功发送条数 */
    public int relayBatch() {
        Integer sent = tx.execute(status -> doBatch());
        return sent == null ? 0 : sent;
    }

    private int doBatch() {
        List<Row> rows = jdbc.query(
                "SELECT id, topic, msg_key, event_type, payload::text AS payload, attempts FROM outbox_event "
                        + "WHERE status = 'PENDING' AND next_attempt_at <= now() "
                        + "ORDER BY created_at LIMIT ? FOR UPDATE SKIP LOCKED",
                (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("topic"),
                        rs.getString("msg_key"), rs.getString("event_type"), rs.getString("payload"),
                        rs.getInt("attempts")),
                props.getBatchSize());
        int sent = 0;
        for (Row r : rows) {
            try {
                ProducerRecord<String, String> rec = new ProducerRecord<>(r.topic(), r.key(), r.payload());
                rec.headers().add("eventType", r.eventType().getBytes(StandardCharsets.UTF_8));
                rec.headers().add("eventId", r.id().toString().getBytes(StandardCharsets.UTF_8));
                kafka.send(rec).get(props.getSendTimeout().toMillis(), TimeUnit.MILLISECONDS);
                jdbc.update("UPDATE outbox_event SET status = 'SENT', sent_at = now(), last_error = NULL "
                        + "WHERE id = ?", r.id());
                sent++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                markFailure(r, e);
                break;
            } catch (Exception e) {
                markFailure(r, e);
                break; // Kafka 不可用时不逐条等超时；也避免同 key 后续消息越过失败消息
            }
        }
        return sent;
    }

    private void markFailure(Row r, Exception e) {
        int attempts = r.attempts() + 1;
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        String err = String.valueOf(cause);
        if (err.length() > 1000) {
            err = err.substring(0, 1000);
        }
        if (attempts >= props.getMaxAttempts()) {
            log.error("Outbox 事件超过最大重试次数，标记 FAILED: id={}, topic={}, type={}, attempts={}, error={}",
                    r.id(), r.topic(), r.eventType(), attempts, err);
            jdbc.update("UPDATE outbox_event SET status = 'FAILED', attempts = ?, last_error = ? WHERE id = ?",
                    attempts, err, r.id());
            return;
        }
        Instant next = Instant.now().plus(backoff(r.attempts()));
        log.warn("Outbox 发送失败，退避重试: id={}, attempts={}, next={}, error={}", r.id(), attempts, next, err);
        jdbc.update("UPDATE outbox_event SET attempts = ?, next_attempt_at = ?, last_error = ? WHERE id = ?",
                attempts, Timestamp.from(next), err, r.id());
    }

    /** min(base * 2^attemptsSoFar, max)，避免移位溢出。 */
    Duration backoff(int attemptsSoFar) {
        Duration max = props.getBackoffMax();
        long factor = 1L << Math.min(attemptsSoFar, 30);
        Duration base = props.getBackoffBase();
        if (base.compareTo(max.dividedBy(factor)) > 0) {
            return max;
        }
        return base.multipliedBy(factor);
    }
}
