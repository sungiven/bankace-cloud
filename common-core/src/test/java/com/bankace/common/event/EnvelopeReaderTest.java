package com.bankace.common.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.EventJson;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EnvelopeReaderTest {

    record Booked(String dealNo, BigDecimal usdEquivalent) {}

    private final EnvelopeReader reader = new EnvelopeReader(Map.of("DealBooked", Booked.class));

    private static String json(EventEnvelope<?> env) throws Exception {
        return EventJson.mapper().writeValueAsString(env);
    }

    @Test
    void knownTypeIsMappedToPayloadClass() throws Exception {
        var env = EventEnvelope.of("DealBooked", "Deal", "FX-1", "service-treasury",
                Map.of("dealNo", "FX-1", "usdEquivalent", new BigDecimal("1000000.10")));
        Optional<EventEnvelope<?>> got = reader.read(json(env));
        assertThat(got).isPresent();
        assertThat(got.get().eventId()).isEqualTo(env.eventId());
        assertThat(got.get().eventType()).isEqualTo("DealBooked");
        assertThat(got.get().payload()).isInstanceOf(Booked.class);
        Booked p = (Booked) got.get().payload();
        assertThat(p.dealNo()).isEqualTo("FX-1");
        assertThat(p.usdEquivalent()).isEqualByComparingTo("1000000.10");
    }

    @Test
    void unknownTypeIsSkipped() throws Exception {
        var env = EventEnvelope.of("DealSubmitted", "Deal", "FX-1", "service-treasury", Map.of("dealNo", "FX-1"));
        assertThat(reader.read(json(env))).isEmpty();
    }

    @Test
    void brokenJsonIsInvalid() {
        assertThatThrownBy(() -> reader.read("{not json")).isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> reader.read("[1,2]")).isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> reader.read(null)).isInstanceOf(InvalidEventException.class);
    }

    @Test
    void missingEventIdIsInvalid() {
        assertThatThrownBy(() -> reader.read("{\"eventType\":\"DealBooked\",\"payload\":{\"dealNo\":\"FX-1\"}}"))
                .isInstanceOf(InvalidEventException.class);
    }

    @Test
    void missingEventTypeIsInvalid() {
        assertThatThrownBy(() -> reader.read(
                "{\"eventId\":\"6f1c4c1e-8a4e-4c55-9d8f-2a0f4b1c9e11\",\"payload\":{\"dealNo\":\"FX-1\"}}"))
                .isInstanceOf(InvalidEventException.class);
    }

    @Test
    void unmappablePayloadIsInvalid() {
        assertThatThrownBy(() -> reader.read("{\"eventId\":\"6f1c4c1e-8a4e-4c55-9d8f-2a0f4b1c9e11\","
                + "\"eventType\":\"DealBooked\",\"payload\":{\"usdEquivalent\":\"abc\"}}"))
                .isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> reader.read("{\"eventId\":\"6f1c4c1e-8a4e-4c55-9d8f-2a0f4b1c9e11\","
                + "\"eventType\":\"DealBooked\"}"))
                .isInstanceOf(InvalidEventException.class);
    }
}
