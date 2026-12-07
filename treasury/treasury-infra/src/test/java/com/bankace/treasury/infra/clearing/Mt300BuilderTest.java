package com.bankace.treasury.infra.clearing;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.infra.trading.DealEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class Mt300BuilderTest {
    final Mt300Builder builder = new Mt300Builder();

    static DealEntity deal(Side side, String rate, String counter) {
        DealEntity d = new DealEntity("FX-2026-000001");
        d.setSide(side);
        d.setPair("EUR/USD");
        d.setBaseCcy("EUR");
        d.setTermCcy("USD");
        d.setNotional(new BigDecimal("1000000.00"));
        d.setClientRate(new BigDecimal(rate));
        d.setCounterAmount(new BigDecimal(counter));
        d.setTradeDate(LocalDate.of(2026, 11, 11));
        d.setValueDate(LocalDate.of(2026, 11, 13));
        return d;
    }

    @Test
    void mt300Case1() {
        String m = builder.build(deal(Side.BUY, "1.08540000", "1085400.00"), "BKACKZKA", "CITIUS33");
        assertThat(m).contains(":32B:USD1085400,", ":33B:EUR1000000,", ":36:1,0854", ":82A:BKACKZKA",
                ":87A:CITIUS33", ":30V:20261113");
        assertThat(m).isEqualTo("{1:F01BKACKZKAXXXX0000000000}{2:I300CITIUS33XXXXN}{4:\r\n"
                + ":15A:\r\n"
                + ":20:FX-2026-000001\r\n"
                + ":22A:NEWT\r\n"
                + ":82A:BKACKZKA\r\n"
                + ":87A:CITIUS33\r\n"
                + ":15B:\r\n"
                + ":30T:20261111\r\n"
                + ":30V:20261113\r\n"
                + ":36:1,0854\r\n"
                + ":32B:USD1085400,\r\n"
                + ":33B:EUR1000000,\r\n"
                + "-}");
    }

    @Test
    void sellMirrors32BAnd33B() {
        String m = builder.build(deal(Side.SELL, "1.08460000", "1084600.00"), "BKACKZKA", "CHASGB2L");
        assertThat(m).contains(":32B:EUR1000000,\r\n:33B:USD1084600,", ":36:1,0846", ":87A:CHASGB2L");
    }
}
