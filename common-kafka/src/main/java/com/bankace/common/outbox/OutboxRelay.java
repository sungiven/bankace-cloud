package com.bankace.common.outbox;

import com.bankace.common.persistence.SchemaNames;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
 * 轮询 Relay。
 * <p>每批在单个事务内完成 SELECT ... FOR UPDATE SKIP LOCKED 与状态更新，并先取
 * {@code pg_try_advisory_xact_lock}：同一时刻只有一个实例在发送，避免同 key 的不同行被并发发送。
 * <p>同 topic+msg_key 严格按 seq 保序（队头阻塞）：只有“其前面没有未 SENT 行”的 PENDING 行才会被选中，
 * 因此前一条退避中/FAILED 时，后续同 key 事件不会越过它。FAILED 行会一直阻塞其 key，直到运维处理，例如：
 * <pre>UPDATE &lt;schema&gt;.outbox_event SET status='PENDING', attempts=0, next_attempt_at=now()
 *  WHERE status='FAILED' AND topic=? AND msg_key=?;</pre>
 * （确认放弃该事件则改为 status='SENT'。）
 * <p>顺序依据 seq（序号分配顺序）：同一聚合的写事务必须由调用方串行化（如对聚合行加悲观/乐观锁），
 * 否则并发事务的提交顺序可能与 seq 不一致。
 * <p>语义为至少一次投递：Kafka 发送成功后若事务提交失败，该行会被重发，消费方须幂等。
 */
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    /** 串行化各 relay 实例的批次（事务级 advisory lock）。 */
    static final long ADVISORY_LOCK_KEY = 0x62616E6B4F425831L;

    private record Row(UUID id, String topic, String key, String eventType, String payload, int attempts,
                       String traceId) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final KafkaTemplate<String, String> kafka;
    private final OutboxProperties props;
    /** schema 限定的表名（{@code bankace.outbox.schema}，已校验）。 */
    private final String table;

    public OutboxRelay(JdbcTemplate jdbc, TransactionTemplate tx, KafkaTemplate<String, String> kafka,
                       OutboxProperties props) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.kafka = kafka;
        this.props = props;
        this.table = SchemaNames.require(props.getSchema(), "bankace.outbox.schema") + ".outbox_event";
    }

    @Scheduled(fixedDelayString = "${bankace.outbox.poll-interval:500ms}")
    public void poll() {
        try {
            // 队头阻塞下每批每个 key 至多推进一行，连续排空直到无可发送行（设上限防止饥饿）
            for (int i = 0; i < 100 && relayBatch() > 0; i++) {
                // keep draining
            }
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
        Boolean locked = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, ADVISORY_LOCK_KEY);
        if (!Boolean.TRUE.equals(locked)) {
            return 0; // 另一个 relay 实例正在发送
        }
        List<Row> rows = jdbc.query(
                "SELECT o.id, o.topic, o.msg_key, o.event_type, o.payload::text AS payload, o.attempts, "
                        + "o.payload->>'traceId' AS trace_id FROM " + table + " o WHERE o.status = 'PENDING' AND o.next_attempt_at <= now() "
                        + "AND NOT EXISTS (SELECT 1 FROM " + table + " e WHERE e.topic = o.topic "
                        + "AND e.msg_key = o.msg_key AND e.seq < o.seq AND e.status <> 'SENT') "
                        + "ORDER BY o.seq LIMIT ? FOR UPDATE OF o SKIP LOCKED",
                (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("topic"),
                        rs.getString("msg_key"), rs.getString("event_type"), rs.getString("payload"),
                        rs.getInt("attempts"), rs.getString("trace_id")),
                props.getBatchSize());
        int sent = 0;
        for (Row r : rows) {
            try {
                ProducerRecord<String, String> rec = new ProducerRecord<>(r.topic(), r.key(), r.payload());
                rec.headers().add("eventType", r.eventType().getBytes(StandardCharsets.UTF_8));
                rec.headers().add("eventId", r.id().toString().getBytes(StandardCharsets.UTF_8));
                if (r.traceId() != null && !r.traceId().isEmpty()) {
                    rec.headers().add("traceId", r.traceId().getBytes(StandardCharsets.UTF_8));
                }
                kafka.send(rec).get(props.getSendTimeout().toMillis(), TimeUnit.MILLISECONDS);
                jdbc.update("UPDATE " + table + " SET status = 'SENT', sent_at = now(), last_error = NULL "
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
            jdbc.update("UPDATE " + table + " SET status = 'FAILED', attempts = ?, last_error = ? WHERE id = ?",
                    attempts, err, r.id());
            return;
        }
        long delayMs = backoff(r.attempts()).toMillis();
        log.warn("Outbox 发送失败，{}ms 后重试: id={}, attempts={}, error={}", delayMs, r.id(), attempts, err);
        // 用数据库时间计算，避免 JVM 与 DB 时钟偏差扭曲退避
        jdbc.update("UPDATE " + table + " SET attempts = ?, "
                        + "next_attempt_at = now() + (?::bigint) * interval '1 millisecond', last_error = ? WHERE id = ?",
                attempts, delayMs, err, r.id());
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
