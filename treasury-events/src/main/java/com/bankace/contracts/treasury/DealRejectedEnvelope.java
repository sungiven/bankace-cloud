package com.bankace.contracts.treasury;

import java.time.Instant;
import java.util.UUID;

/** {@link DealRejected} 的事件信封（eventType = {@value DealEventTypes#REJECTED}）。 */
public record DealRejectedEnvelope(UUID eventId, String eventType, int eventVersion, String aggregateType,
                                   String aggregateId, Instant occurredAt, String producer, String traceId,
                                   DealRejected payload) implements TreasuryEventEnvelope {
}
