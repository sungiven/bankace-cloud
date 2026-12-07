package com.bankace.treasury.infra.trading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.AbstractTreasuryIT;
import com.bankace.treasury.application.check.PreTradeChecker;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.pricing.*;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.CurrencyPair;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PreTradeCheckerIT extends AbstractTreasuryIT {
    static final LocalDate VD = LocalDate.of(2026, 11, 13);

    @Autowired PreTradeChecker checker;
    @Autowired PricingEngine engine;
    @Autowired ReferenceDataService refdata;

    QuoteTerms req(String cp, Side side, String notional, String spread, LocalDate vd, String contract) {
        return new QuoteTerms("EUR/USD", side, new BigDecimal(notional), SpreadMethod.PIPS,
                new BigDecimal(spread), cp, vd, contract);
    }

    QuoteTerms case1() {
        return req("CITI_FX", Side.BUY, "1000000", "2", VD, "SVC-2026-331");
    }

    List<CheckResult> run(QuoteTerms r) {
        CurrencyPair cp = refdata.currencyPair(r.pair());
        PricingResult p = engine.price(new PricingRequest(cp.baseCcy(), cp.termCcy(), cp.mid(), cp.pip(),
                cp.oneSidePips(), r.side(), r.notional(), r.spreadMethod(), r.spreadValue(),
                refdata.currency(cp.baseCcy()).usdPer()));
        return checker.check(r, p);
    }

    boolean has(List<CheckResult> l, CheckCode c, CheckLevel lv) {
        return l.stream().anyMatch(x -> x.code() == c && x.level() == lv);
    }

    @Test
    void case1PassesWithContractBackfillWarningOnly() {
        assertThat(run(case1())).extracting(CheckResult::code, CheckResult::level)
                .containsExactly(Tuple.tuple(CheckCode.CONTRACT_BACKFILL, CheckLevel.WARN));
    }

    @Test
    void residentBuyOver50kWithoutContractIsBlocked() {
        assertThat(has(run(req("CITI_FX", Side.BUY, "1000000", "2", VD, null)),
                CheckCode.CONTRACT_REQUIRED, CheckLevel.BLOCK)).isTrue();
    }

    @Test
    void nonResidentDoesNotNeedContract() {
        assertThat(run(req("JPM_LDN", Side.BUY, "100000", "2", VD, null)))
                .noneMatch(x -> x.code() == CheckCode.CONTRACT_REQUIRED || x.code() == CheckCode.CONTRACT_BACKFILL);
    }

    @Test
    void valueDateInPastIsBlocked() {
        assertThat(has(run(req("CITI_FX", Side.BUY, "1000000", "2", LocalDate.of(2026, 11, 10), "SVC-2026-331")),
                CheckCode.VALUE_DATE_IN_PAST, CheckLevel.BLOCK)).isTrue();
    }

    @Test
    void termCurrencyHolidayIsBlocked() {
        // 2026-07-03 仅 USD(term) 假日，EUR(base) 营业日（同时早于业务日，两项独立报告）
        assertThat(has(run(req("CITI_FX", Side.BUY, "1000000", "2", LocalDate.of(2026, 7, 3), "SVC-2026-331")),
                CheckCode.VALUE_DATE_NON_BUSINESS, CheckLevel.BLOCK)).isTrue();
    }

    @Test
    void nonSpotValueDateIsBlocked() {
        // 业务日 2026-11-11(周三) → 即期 2026-11-13(周五)；11-16(周一) 是营业日但非即期
        List<CheckResult> l = run(req("CITI_FX", Side.BUY, "1000000", "2", LocalDate.of(2026, 11, 16), "SVC-2026-331"));
        CheckResult r = l.stream().filter(x -> x.code() == CheckCode.VALUE_DATE_NOT_SPOT).findFirst().orElseThrow();
        assertThat(r.level()).isEqualTo(CheckLevel.BLOCK);
        assertThat(r.details()).containsEntry("expected", VD).containsEntry("actual", LocalDate.of(2026, 11, 16));
        assertThat(l).noneMatch(x -> x.code() == CheckCode.VALUE_DATE_NON_BUSINESS
                || x.code() == CheckCode.VALUE_DATE_IN_PAST);
    }

    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void missingLimitLineIsBlockedFailClosed() {
        jdbc.update("INSERT INTO treasury.counterparty (code, name, bic, resident) VALUES ('NOLIMIT_CP', 'No Limit', 'NOLMUS33', false)");
        try {
            List<CheckResult> l = run(req("NOLIMIT_CP", Side.BUY, "100", "2", VD, null));
            CheckResult r = l.stream().filter(x -> x.code() == CheckCode.LIMIT_EXCEEDED).findFirst().orElseThrow();
            assertThat(r.level()).isEqualTo(CheckLevel.BLOCK);
            assertThat(r.details()).containsEntry("level", "COUNTERPARTY").containsEntry("refKey", "NOLIMIT_CP")
                    .containsEntry("configured", false);
        } finally {
            jdbc.update("DELETE FROM treasury.counterparty WHERE code = 'NOLIMIT_CP'");
        }
    }

    @Test
    void fingerprintTreatsBlankContractNoAsNull() {
        assertThat(req("CITI_FX", Side.BUY, "100", "2", VD, "  ").fingerprint())
                .isEqualTo(req("CITI_FX", Side.BUY, "100.00", "2", VD, null).fingerprint());
    }

    @Test
    void counterpartyLimitWarnsAt80AndBlocksAt100() {
        List<CheckResult> warn = run(req("JPM_LDN", Side.BUY, "1", "2", VD, null));
        CheckResult w = warn.stream().filter(x -> x.code() == CheckCode.LIMIT_WARNING).findFirst().orElseThrow();
        assertThat(w.level()).isEqualTo(CheckLevel.WARN);
        assertThat(w.details()).containsEntry("level", "COUNTERPARTY").containsEntry("refKey", "JPM_LDN");
        BigDecimal ratio = (BigDecimal) w.details().get("ratio");
        assertThat(ratio).isEqualByComparingTo("85.00");
        assertThat(ratio.scale()).isEqualTo(2);

        assertThat(has(run(req("JPM_LDN", Side.BUY, "900000", "2", VD, null)),
                CheckCode.LIMIT_EXCEEDED, CheckLevel.BLOCK)).isTrue();
    }

    @Test
    void insufficientCounterpartyBalanceIsBlocked() {
        assertThat(has(run(req("CITI_FX", Side.BUY, "5000000", "2", VD, "SVC-2026-331")),
                CheckCode.INSUFFICIENT_BALANCE, CheckLevel.BLOCK)).isTrue();
    }

    @Test
    void deviationOver5PercentIsBlocked() {
        assertThat(has(run(req("JPM_LDN", Side.BUY, "100000", "600", VD, null)),
                CheckCode.DEVIATION_BLOCKED, CheckLevel.BLOCK)).isTrue();
        assertThat(has(run(req("JPM_LDN", Side.BUY, "100000", "60", VD, null)),
                CheckCode.DEVIATION_AUTH_REQUIRED, CheckLevel.WARN)).isTrue();
    }

    @Test
    void notionalChecks() {
        assertThat(has(run(req("JPM_LDN", Side.BUY, "0", "2", VD, null)),
                CheckCode.NOTIONAL_NOT_POSITIVE, CheckLevel.BLOCK)).isTrue();
        assertThat(has(run(req("JPM_LDN", Side.BUY, "100.123", "2", VD, null)),
                CheckCode.NOTIONAL_PRECISION, CheckLevel.BLOCK)).isTrue();
    }

    @Test
    void sellChecksBaseBalanceAndUnknownReferencesAreRejected() {
        // CITI EUR 余额 2,000,000：卖出 3,000,000 EUR 不足
        assertThat(has(run(req("CITI_FX", Side.SELL, "3000000", "2", VD, null)),
                CheckCode.INSUFFICIENT_BALANCE, CheckLevel.BLOCK)).isTrue();
        assertThatThrownBy(() -> run(req("NOPE", Side.BUY, "100", "2", VD, null)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> run(req("CITI_FX", Side.BUY, "100", "2", VD, "NO-SUCH")))
                .isInstanceOf(BusinessException.class);
    }
}
