package com.bankace.contracts.treasury;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.EventJson;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** 具体信封与泛型 {@link EventEnvelope} 的 JSON 完全一致（Kafka 线上格式、DLT 回灌、EnvelopeReader 兼容）。 */
class TreasuryEventEnvelopeJsonTest {

    @Test
    void envelopeComponentsMatchEventEnvelopeInOrder() {
        List<String> generic = Arrays.stream(EventEnvelope.class.getRecordComponents()).map(c -> c.getName()).toList();
        for (Class<?> c : TreasuryEventEnvelope.class.getPermittedSubclasses()) {
            assertThat(Arrays.stream(c.getRecordComponents()).map(rc -> rc.getName()).toList())
                    .as(c.getSimpleName()).isEqualTo(generic);
        }
    }

    @Test
    void serializedJsonEqualsGenericEnvelopeJson() throws Exception {
        UUID id = UUID.randomUUID();
        Instant at = Instant.parse("2026-11-11T05:00:00Z");
        DealSubmitted p = new DealSubmitted("FX-2026-000001", "EUR/USD", DealSide.BUY, new BigDecimal("1000000"),
                new BigDecimal("1.0854"), "CITI_FX", "U-chenming");
        var specific = new DealSubmittedEnvelope(id, DealEventTypes.SUBMITTED, 1, "Deal", p.dealNo(), at,
                "service-treasury", "req-1", p);
        var generic = new EventEnvelope<>(id, DealEventTypes.SUBMITTED, 1, "Deal", p.dealNo(), at,
                "service-treasury", "req-1", p);
        var m = EventJson.mapper();
        JsonNode a = m.readTree(m.writeValueAsString(specific));
        JsonNode b = m.readTree(m.writeValueAsString(generic));
        assertThat(a).isEqualTo(b);
        List<String> names = new ArrayList<>();
        a.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactly("eventId", "eventType", "eventVersion", "aggregateType", "aggregateId",
                "occurredAt", "producer", "traceId", "payload");
        // 反序列化回具体类型（Modulith 登记表按类名重建事件）
        assertThat(m.readValue(m.writeValueAsString(specific), DealSubmittedEnvelope.class)).isEqualTo(specific);
    }
}
