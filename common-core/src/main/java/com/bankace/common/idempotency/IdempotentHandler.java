package com.bankace.common.idempotency;

import com.bankace.common.persistence.SchemaNames;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 消费幂等：processed_event 去重记录与业务动作处于同一事务，动作失败则去重记录一并回滚。
 * <p>去重表按消费者定位 schema（{@code bankace.idempotency.schemas}：消费者名 → schema），
 * 即写入 {@code <schema>.processed_event}；未配置 schema 的消费者直接拒绝。
 */
public class IdempotentHandler {
    private final JdbcTemplate jdbc;
    /** 消费者名 → 预拼好的 INSERT 语句（schema 名已校验）。 */
    private final Map<String, String> insertSqlByConsumer;

    public IdempotentHandler(JdbcTemplate jdbc, Map<String, String> schemasByConsumer) {
        this.jdbc = jdbc;
        this.insertSqlByConsumer = schemasByConsumer.entrySet().stream().collect(Collectors.toUnmodifiableMap(
                Map.Entry::getKey,
                e -> "INSERT INTO " + SchemaNames.require(e.getValue(), "bankace.idempotency.schemas." + e.getKey())
                        + ".processed_event (consumer, event_id) VALUES (?, ?) ON CONFLICT DO NOTHING"));
    }

    /**
     * @return true 表示首次处理并已执行 action；false 表示重复事件，未执行。
     * @throws IllegalStateException 该消费者未在 {@code bankace.idempotency.schemas} 中配置 schema
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean handleOnce(String consumer, UUID eventId, Runnable action) {
        String sql = insertSqlByConsumer.get(consumer);
        if (sql == null) {
            throw new IllegalStateException("消费者 " + consumer + " 未配置去重表 schema（bankace.idempotency.schemas）");
        }
        int n = jdbc.update(sql, consumer, eventId);
        if (n == 0) {
            return false;
        }
        action.run();
        return true;
    }
}
