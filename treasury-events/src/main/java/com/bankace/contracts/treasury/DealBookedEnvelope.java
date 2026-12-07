package com.bankace.contracts.treasury;

import java.time.Instant;
import java.util.UUID;

/** {@link DealBooked} 的事件信封（eventType = {@value DealEventTypes#BOOKED}）。 */
public record DealBookedEnvelope(UUID eventId, String eventType, int eventVersion, String aggregateType,
                                 String aggregateId, Instant occurredAt, String producer, String traceId,
                                 DealBooked payload) implements TreasuryEventEnvelope {
}
