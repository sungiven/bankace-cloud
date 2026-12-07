package com.bankace.compliance.application.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.InvalidEventException;
import com.bankace.contracts.treasury.DealBooked;
import com.bankace.contracts.treasury.DealEventTypes;
import com.bankace.contracts.treasury.DealSide;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** 入账前的载荷校验：非法载荷抛 InvalidEventException（进死信、不重试）；tradeDate 缺失时按 Asia/Almaty 换算。 */
class MonitoringServiceValidateTest {

    private static DealBooked deal(String dealNo, String cp, String usd, String notional, LocalDate tradeDate,
                                   Instant approvedAt) {
        return new DealBooked(dealNo, "SPOT", DealSide.BUY, "EUR/USD", notional == null ? null : new BigDecimal(notional),
                new BigDecimal("1.0850"), usd == null ? null : new BigDecimal(usd), new BigDecimal("100.00"),
                usd == null ? null : new BigDecimal(usd), cp, tradeDate, LocalDate.of(2026, 12, 9), "FX-BOOK", null,
                "U-maker", "U-checker", approvedAt, 4, "MT300");
    }

    private static EventEnvelope<DealBooked> env(DealBooked d) {
        return new EventEnvelope<>(UUID.randomUUID(), DealEventTypes.BOOKED, 1, "Deal", "X", Instant.now(),
                "service-treasury", null, d);
    }

    private static LocalDate validate(DealBooked d) {
        return MonitoringService.validate(env(d), d);
    }

    @Test
    void invalidPayloadsAreRejected() {
        LocalDate td = LocalDate.of(2026, 12, 7);
        for (DealBooked d : new DealBooked[]{null, deal(" ", "CP", "1", "1", td, null),
                deal("D1", null, "1", "1", td, null), deal("D1", "CP", null, "1", td, null),
                deal("D1", "CP", "0", "1", td, null), deal("D1", "CP", "1", null, td, null),
                deal("D1", "CP", "1", "-1", td, null), deal("D1", "CP", "1", "1", null, null)}) {
            assertThatThrownBy(() -> validate(d)).isInstanceOf(InvalidEventException.class);
        }
    }

    @Test
    void tradeDateWinsElseApprovedAtInAlmaty() {
        assertThat(validate(deal("D1", "CP", "1", "1", LocalDate.of(2026, 12, 7), null)))
                .isEqualTo(LocalDate.of(2026, 12, 7));
        assertThat(validate(deal("D1", "CP", "1", "1", null, Instant.parse("2026-11-10T20:30:00Z"))))
                .isEqualTo(LocalDate.of(2026, 11, 11));
    }
}
