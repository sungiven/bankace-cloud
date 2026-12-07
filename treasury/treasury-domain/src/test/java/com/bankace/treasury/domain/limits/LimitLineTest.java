package com.bankace.treasury.domain.limits;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class LimitLineTest {
    // 种子：JPM_LDN 对手限额 6,000,000，已用 5,100,000
    final LimitLine jpm = new LimitLine(3L, LimitLevel.COUNTERPARTY, "JPM_LDN", "JPM 对手限额",
            new BigDecimal("6000000"), new BigDecimal("5100000"));

    @Test
    void warnsAt80PercentWithTwoDecimalRatio() {
        CheckResult r = jpm.preTradeCheck(BigDecimal.ONE).orElseThrow();
        assertThat(r.code()).isEqualTo(CheckCode.LIMIT_WARNING);
        assertThat(r.level()).isEqualTo(CheckLevel.WARN);
        assertThat(r.details()).containsEntry("level", "COUNTERPARTY").containsEntry("refKey", "JPM_LDN");
        assertThat((BigDecimal) r.details().get("ratio")).isEqualByComparingTo("85.00");
        assertThat(((BigDecimal) r.details().get("ratio")).scale()).isEqualTo(2);
    }

    @Test
    void blocksAt100PercentInclusive() {
        CheckResult r = jpm.preTradeCheck(new BigDecimal("900000")).orElseThrow();
        assertThat(r.code()).isEqualTo(CheckCode.LIMIT_EXCEEDED);
        assertThat(r.level()).isEqualTo(CheckLevel.BLOCK);
        assertThat(jpm.wouldExceed(new BigDecimal("900000"))).isTrue();
        assertThat(jpm.wouldExceed(new BigDecimal("899999.99"))).isFalse();
        assertThat(jpm.exceededOnConsume(new BigDecimal("900000")).details())
                .containsEntry("after", new BigDecimal("6000000")).doesNotContainKey("ratio");
    }

    @Test
    void belowWarnHasNoResultAndConsumeAddsUsage() {
        LimitLine low = new LimitLine(1L, LimitLevel.GROUP, "FX_ALL", "集团", new BigDecimal("1000"), BigDecimal.ZERO);
        assertThat(low.preTradeCheck(new BigDecimal("799.99"))).isEmpty();
        assertThat(low.consume(new BigDecimal("10")).usedAmount()).isEqualByComparingTo("10");
    }

    @Test
    void notConfiguredIsBlockFailClosed() {
        CheckResult r = LimitLine.notConfigured(new LimitKey(LimitLevel.COUNTERPARTY, "X"));
        assertThat(r.level()).isEqualTo(CheckLevel.BLOCK);
        assertThat(r.message()).isEqualTo("COUNTERPARTY/X 未配置限额");
        assertThat(r.details()).containsEntry("configured", false);
        assertThat(LimitKey.spotKeys("CITI_FX")).extracting(LimitKey::refKey).containsExactly("FX_ALL", "CITI_FX", "SPOT");
    }
}
