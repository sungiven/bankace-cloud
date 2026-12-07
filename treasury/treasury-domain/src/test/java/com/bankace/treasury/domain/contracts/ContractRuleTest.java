package com.bankace.treasury.domain.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.pricing.Side;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ContractRuleTest {
    final ContractRule rule = new ContractRule("USD", new BigDecimal("50000"));
    final PurposeContract svc = new PurposeContract("SVC-2026-331", "CITI_FX", "SVC", "服务贸易", "VERIFIED",
            new BigDecimal("2000000"), BigDecimal.ZERO);
    final BigDecimal usd = new BigDecimal("1085000");

    @Test
    void notTriggeredForNonResidentSellUsdBaseOrBelowThreshold() {
        assertThat(rule.check(false, "JPM_LDN", Side.BUY, "EUR", usd, null)).isEmpty();
        assertThat(rule.check(true, "CITI_FX", Side.SELL, "EUR", usd, null)).isEmpty();
        assertThat(rule.check(true, "CITI_FX", Side.BUY, "USD", usd, null)).isEmpty();
        assertThat(rule.check(true, "CITI_FX", Side.BUY, "EUR", new BigDecimal("50000"), null)).isEmpty();
    }

    @Test
    void missingContractBlocks() {
        CheckResult r = rule.check(true, "CITI_FX", Side.BUY, "EUR", usd, null).orElseThrow();
        assertThat(r.code()).isEqualTo(CheckCode.CONTRACT_REQUIRED);
        assertThat(r.level()).isEqualTo(CheckLevel.BLOCK);
        assertThat(r.details()).containsOnlyKeys("usdEquivalent", "thresholdUsd");
    }

    @Test
    void validContractYieldsBackfillWarning() {
        CheckResult r = rule.check(true, "CITI_FX", Side.BUY, "EUR", usd, svc).orElseThrow();
        assertThat(r.code()).isEqualTo(CheckCode.CONTRACT_BACKFILL);
        assertThat(r.level()).isEqualTo(CheckLevel.WARN);
        assertThat(r.details()).containsEntry("contractNo", "SVC-2026-331");
    }

    @Test
    void foreignStatusAndInsufficientContractsBlockWithReason() {
        assertThat(svc.unavailableReason("OTHER", usd)).isEqualTo("合同不属于该对手");
        PurposeContract draft = new PurposeContract("C", "CITI_FX", "SVC", "x", "DRAFT", new BigDecimal("2000000"),
                BigDecimal.ZERO);
        assertThat(draft.unavailableReason("CITI_FX", usd)).isEqualTo("合同状态不可用: DRAFT");
        assertThat(svc.unavailableReason("CITI_FX", new BigDecimal("2000000.01"))).isEqualTo("合同可用额度不足");
        assertThat(svc.consume(usd).available()).isEqualByComparingTo("915000");
        CheckResult r = rule.check(true, "CITI_FX", Side.BUY, "EUR", new BigDecimal("3000000"), svc).orElseThrow();
        assertThat(r.details()).containsEntry("contractNo", "SVC-2026-331").containsKey("available");
    }
}
