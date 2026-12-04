package com.bankace.common.event;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EventEnvelopeTest {
    @Test void envelopeRoundTripsJsonWithPlainBigDecimal() throws Exception {
        var env = EventEnvelope.of("DealBooked", "Deal", "FX-2026-1", "service-treasury", Map.of("amount", new BigDecimal("1E+6")));
        String json = EventJson.mapper().writeValueAsString(env);
        assertThat(json).contains("\"amount\":1000000").contains("\"eventVersion\":1");
        assertThat(EventJson.mapper().readValue(json, EventEnvelope.class).eventId()).isEqualTo(env.eventId());
    }
}
