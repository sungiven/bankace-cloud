package com.bankace.common.outbox;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.EventJson;
import com.bankace.common.persistence.SchemaNames;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 在调用方的业务事务内写 {@code <schema>.outbox_event}；无事务则拒绝（MANDATORY）。 */
public class OutboxPublisher {
    private final JdbcTemplate jdbc;
    private final String insertSql;

    /** @param schema outbox_event 所在 schema（{@code bankace.outbox.schema}），须匹配 {@code [a-z_]+} */
    public OutboxPublisher(JdbcTemplate jdbc, String schema) {
        this.jdbc = jdbc;
        this.insertSql = "INSERT INTO " + SchemaNames.require(schema, "bankace.outbox.schema")
                + ".outbox_event (id, topic, msg_key, event_type, payload) VALUES (?, ?, ?, ?, ?::jsonb)";
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(String topic, String key, EventEnvelope<?> envelope) {
        String json;
        try {
            json = EventJson.mapper().writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("事件序列化失败: " + envelope.eventType(), e);
        }
        jdbc.update(insertSql, envelope.eventId(), topic, key, envelope.eventType(), json);
    }
}
