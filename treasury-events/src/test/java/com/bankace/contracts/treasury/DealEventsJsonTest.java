package com.bankace.contracts.treasury;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.common.event.EventJson;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DealEventsJsonTest {

    private static DealBooked sample() {
        return new DealBooked("FX-2026-1", "FX_SPOT", DealSide.BUY, "EUR/USD", new BigDecimal("1000000"),
                new BigDecimal("1.08540000"), new BigDecimal("1085400.00"), new BigDecimal("400.00"),
                new BigDecimal("1085000.00"), "CP001", LocalDate.parse("2026-11-11"), LocalDate.parse("2026-11-13"),
                "BOOK1", "C-1", "maker", "checker", Instant.parse("2026-11-11T05:00:00Z"), 4, "MT300-1");
    }

    @Test
    void dealBookedRoundTripsWithTradeDateAndExactAmounts() throws Exception {
        var m = EventJson.mapper();
        String json = m.writeValueAsString(sample());
        assertThat(json).contains("\"tradeDate\":\"2026-11-11\"").contains("\"side\":\"BUY\"");
        DealBooked back = m.readValue(json, DealBooked.class);
        DealBooked s = sample();
        assertThat(back.notional()).isEqualByComparingTo(s.notional());
        assertThat(back.clientRate()).isEqualByComparingTo(s.clientRate());
        assertThat(back.counterAmount()).isEqualByComparingTo(s.counterAmount());
        assertThat(back.spreadIncome()).isEqualByComparingTo(s.spreadIncome());
        assertThat(back.usdEquivalent()).isEqualByComparingTo(s.usdEquivalent());
        assertThat(back.tradeDate()).isEqualTo(s.tradeDate());
        assertThat(back.side()).isEqualTo(DealSide.BUY);
        assertThat(back.approvedAt()).isEqualTo(s.approvedAt());
    }

    @Test
    void legacyJsonWithoutTradeDateDeserializes() throws Exception {
        var m = EventJson.mapper();
        var node = (ObjectNode) m.readTree(m.writeValueAsString(sample()));
        node.remove("tradeDate");
        DealBooked back = m.readValue(node.toString(), DealBooked.class);
        assertThat(back.tradeDate()).isNull();
        assertThat(back.dealNo()).isEqualTo("FX-2026-1");
        assertThat(back.valueDate()).isEqualTo(LocalDate.parse("2026-11-13"));
        assertThat(back.usdEquivalent()).isEqualByComparingTo("1085000.00");
    }

    @Test
    @SuppressWarnings("unchecked")
    void envelopeMapPayloadKeepsBigDecimal() throws Exception {
        var m = EventJson.mapper();
        Map<String, Object> map = m.readValue(m.writeValueAsString(sample()), Map.class);
        // 无小数点的整数金额按 JSON 语义反序列化为 Integer/Long（USE_BIG_DECIMAL_FOR_FLOATS 只管浮点），
        // 消费方需用 new BigDecimal(String.valueOf(x)) 归一；带小数的一律 BigDecimal，不丢精度。
        assertThat(map.get("notional")).isNotInstanceOf(Double.class);
        assertThat(map.get("clientRate")).isInstanceOf(BigDecimal.class);
        assertThat((BigDecimal) map.get("usdEquivalent")).isEqualByComparingTo("1085000.00");
    }
}
