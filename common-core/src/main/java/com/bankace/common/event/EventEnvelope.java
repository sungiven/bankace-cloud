package com.bankace.common.event;

import java.time.Instant;
import java.util.UUID;
import org.slf4j.MDC;

public record EventEnvelope<T>(UUID eventId, String eventType, int eventVersion, String aggregateType,
                               String aggregateId, Instant occurredAt, String producer, String traceId, T payload) {

    public static <T> EventEnvelope<T> of(String eventType, String aggregateType, String aggregateId,
                                          String producer, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, 1, aggregateType, aggregateId,
                Instant.now(), producer, MDC.get("requestId"), payload);
    }
}
