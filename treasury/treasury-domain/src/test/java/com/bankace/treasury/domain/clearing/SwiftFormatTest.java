package com.bankace.treasury.domain.clearing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SwiftFormatTest {
    @Test
    void swiftFormat() {
        assertThat(SwiftFormat.amount(new BigDecimal("1085400"))).isEqualTo("1085400,");
        assertThat(SwiftFormat.amount(new BigDecimal("1085400.00"))).isEqualTo("1085400,");
        assertThat(SwiftFormat.amount(new BigDecimal("1E+6"))).isEqualTo("1000000,");
        assertThat(SwiftFormat.amount(new BigDecimal("200.5"))).isEqualTo("200,5");
        assertThat(SwiftFormat.amount(new BigDecimal("200.50"))).isEqualTo("200,5");
        assertThat(SwiftFormat.rate(new BigDecimal("1.0854"))).isEqualTo("1,0854");
        assertThat(SwiftFormat.rate(new BigDecimal("1.08540000"))).isEqualTo("1,0854");
        assertThat(SwiftFormat.rate(new BigDecimal("475.00000000"))).isEqualTo("475,");
    }
}
