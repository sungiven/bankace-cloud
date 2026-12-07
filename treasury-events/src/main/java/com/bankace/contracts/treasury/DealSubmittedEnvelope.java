package com.bankace.contracts.treasury;

import java.time.Instant;
import java.util.UUID;

/** {@link DealSubmitted} 的事件信封（eventType = {@value DealEventTypes#SUBMITTED}）。 */
public record DealSubmittedEnvelope(UUID eventId, String eventType, int eventVersion, String aggregateType,
                                    String aggregateId, Instant occurredAt, String producer, String traceId,
                                    DealSubmitted payload) implements TreasuryEventEnvelope {
}
