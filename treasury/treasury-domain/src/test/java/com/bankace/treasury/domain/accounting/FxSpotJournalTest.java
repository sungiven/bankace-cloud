package com.bankace.treasury.domain.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealStatus;
import com.bankace.treasury.domain.deal.TestDeals;
import com.bankace.treasury.domain.pricing.Side;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 原 treasury-infra {@code AccountingServiceTest}：即期分录生成的纯计算（科目名由查找函数提供）。 */
class FxSpotJournalTest {
    static final LocalDate DAY = LocalDate.of(2026, 11, 11);
    static final AccountNames NAMES = (code, ccy) -> Optional.of("acct");

    static Deal deal(Side side, String rate, String counter, String spread, String contract) {
        return TestDeals.eurUsd(side, rate, counter, spread, contract);
    }

    static List<JournalEntry> post(Deal d) {
        return FxSpotJournal.build(d, DAY, NAMES);
    }

    @Test
    void buyCase1JournalHasFiveBalancedLines() {
        List<JournalEntry> lines = post(deal(Side.BUY, "1.08540000", "1085400.00", "200.00", "SVC-2026-331"));
        assertThat(lines).extracting(JournalEntry::dc, JournalEntry::accountCode,
                JournalEntry::currency, e -> e.amount().toPlainString())
                .containsExactly(
                        tuple("D", "1801", "EUR", "1000000.00"),
                        tuple("C", "2101", "EUR", "1000000.00"),
                        tuple("D", "2101", "USD", "1085400.00"),
                        tuple("C", "1801", "USD", "1085200.00"),
                        tuple("C", "6011", "USD", "200.00"));
        assertThat(lines).extracting(JournalEntry::lineNo).containsExactly(1, 2, 3, 4, 5);
        assertThat(lines).allSatisfy(e -> {
            assertThat(e.memo()).contains("SVC-2026-331").isEqualTo("FX-2026-000001 · SVC-2026-331");
            assertThat(e.entryDate()).isEqualTo(LocalDate.of(2026, 11, 11));
            assertThat(e.dealNo()).isEqualTo("FX-2026-000001");
            assertThat(e.accountName()).isEqualTo("acct");
        });
    }

    @Test
    void sellJournalMirrors() {
        List<JournalEntry> lines = post(deal(Side.SELL, "1.08460000", "1084600.00", "200.00", null));
        assertThat(lines).extracting(JournalEntry::dc, JournalEntry::accountCode,
                JournalEntry::currency, e -> e.amount().toPlainString())
                .containsExactly(
                        tuple("D", "2101", "EUR", "1000000.00"),
                        tuple("C", "1801", "EUR", "1000000.00"),
                        tuple("D", "1801", "USD", "1084800.00"),
                        tuple("C", "2101", "USD", "1084600.00"),
                        tuple("C", "6011", "USD", "200.00"));
        assertThat(lines.get(0).memo()).isEqualTo("FX-2026-000001");
    }

    @Test
    void nonUsdPairBuyBalancesPerCurrency() {
        Deal d = TestDeals.deal("FX-2026-000001", Side.BUY, "USD/KZT", "USD", "KZT", "476.00000000",
                "476000000.00", "400000.00", null, DealStatus.PENDING_REVIEW, "U-maker");
        List<JournalEntry> lines = post(d);
        assertThat(lines).extracting(JournalEntry::currency).containsExactly("USD", "USD", "KZT", "KZT", "KZT");
        assertThat(lines.get(3).amount()).isEqualByComparingTo("475600000.00");
    }

    @Test
    void zeroSpreadIncomeLineIsOmitted() {
        List<JournalEntry> lines = post(deal(Side.BUY, "1.08520000", "1085200.00", "0.00", null));
        assertThat(lines).extracting(JournalEntry::accountCode).containsExactly("1801", "2101", "2101", "1801");
        assertThat(lines).extracting(JournalEntry::lineNo).containsExactly(1, 2, 3, 4);
        assertThat(lines).allSatisfy(e -> assertThat(e.amount().signum()).isPositive());
    }

    @Test
    void negativeAmountIsRejected() {
        assertThatThrownBy(() -> post(deal(Side.BUY, "1.08520000", "1085200.00", "-1.00", null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("不得为负");
    }

    @Test
    void unbalancedJournalIsRejected() {
        LocalDate day = LocalDate.of(2026, 11, 11);
        List<JournalEntry> bad = List.of(
                new JournalEntry("X", 1, day, "1801", "a", "EUR", "D", new BigDecimal("1.00"), null),
                new JournalEntry("X", 2, day, "2101", "a", "EUR", "C", new BigDecimal("0.99"), null));
        assertThatThrownBy(() -> FxSpotJournal.assertBalanced(bad))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("EUR");
    }
}
