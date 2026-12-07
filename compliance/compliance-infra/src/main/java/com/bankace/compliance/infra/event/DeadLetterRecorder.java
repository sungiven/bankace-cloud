package com.bankace.compliance.infra.event;

import com.bankace.common.event.EventJson;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 进程内投递的死信记录（单体形态，对应微服务的 DLT）：原始信封 JSON、异常写入 {@code compliance.dead_letter_event}，
 * 独立事务（REQUIRES_NEW），不受调用方事务回滚影响。
 */
@Component
public class DeadLetterRecorder {
    private static final Logger log = LoggerFactory.getLogger(DeadLetterRecorder.class);

    private final JdbcTemplate jdbc;

    public DeadLetterRecorder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String consumer, String envelopeJson, Throwable error) {
        UUID eventId = eventId(envelopeJson);
        log.error("事件进入死信表: consumer={}, eventId={}, error={}", consumer, eventId, String.valueOf(error), error);
        jdbc.update("INSERT INTO compliance.dead_letter_event (consumer, event_id, payload, error) "
                + "VALUES (?, ?, ?::jsonb, ?)", consumer, eventId, envelopeJson, String.valueOf(error));
    }

    private static UUID eventId(String json) {
        try {
            JsonNode id = EventJson.mapper().readTree(json).get("eventId");
            return id == null || !id.isTextual() ? null : UUID.fromString(id.asText());
        } catch (Exception e) {
            return null;
        }
    }
}
