package com.bankace.common.outbox;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.EventJson;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 在调用方的业务事务内写 outbox_event；无事务则拒绝（MANDATORY）。 */
public class OutboxPublisher {
    private final JdbcTemplate jdbc;

    public OutboxPublisher(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(String topic, String key, EventEnvelope<?> envelope) {
        String json;
        try {
            json = EventJson.mapper().writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("事件序列化失败: " + envelope.eventType(), e);
        }
        jdbc.update("INSERT INTO outbox_event (id, topic, msg_key, event_type, payload) "
                        + "VALUES (?, ?, ?, ?, ?::jsonb)",
                envelope.eventId(), topic, key, envelope.eventType(), json);
    }
}
