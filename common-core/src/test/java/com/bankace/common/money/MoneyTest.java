package com.bankace.common.money;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MoneyTest {
    @Test void roundsByCurrencyDecimals() {
        assertThat(Money.round(new BigDecimal("1085400.004"), "USD")).isEqualByComparingTo("1085400.00");
        assertThat(Money.round(new BigDecimal("0.005"), "EUR")).isEqualByComparingTo("0.01");
        assertThat(Money.round(new BigDecimal("0.005"), "KZT").scale()).isEqualTo(2);
        assertThatThrownBy(() -> Money.decimals("XXX")).isInstanceOf(IllegalArgumentException.class);
        assertThat(Money.RATE_SCALE).isEqualTo(8);
    }
}
