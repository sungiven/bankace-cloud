package com.bankace.treasury.infra.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.bankace.treasury.infra.TreasuryProperties;
import com.bankace.treasury.infra.pricing.Side;
import com.bankace.treasury.infra.refdata.GlAccount;
import com.bankace.treasury.infra.refdata.GlAccountRepository;
import com.bankace.treasury.infra.trading.DealEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccountingServiceTest {
    JournalEntryRepository journal = mock(JournalEntryRepository.class);
    GlAccountRepository gl = mock(GlAccountRepository.class);
    AccountingService service;

    @BeforeEach
    void setUp() {
        TreasuryProperties props = new TreasuryProperties();
        props.setBusinessDate(LocalDate.of(2026, 11, 11));
        GlAccount acct = mock(GlAccount.class);
        when(acct.getName()).thenReturn("acct");
        when(gl.findById(any())).thenReturn(Optional.of(acct));
        when(journal.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new AccountingService(journal, gl, props);
    }

    static DealEntity deal(Side side, String rate, String counter, String spread, String contract) {
        DealEntity d = new DealEntity("FX-2026-000001");
        d.setSide(side);
        d.setPair("EUR/USD");
        d.setBaseCcy("EUR");
        d.setTermCcy("USD");
        d.setNotional(new BigDecimal("1000000.00"));
        d.setClientRate(new BigDecimal(rate));
        d.setCounterAmount(new BigDecimal(counter));
        d.setSpreadIncome(new BigDecimal(spread));
        d.setContractNo(contract);
        return d;
    }

    @Test
    void buyCase1JournalHasFiveBalancedLines() {
        List<JournalEntryEntity> lines = service.postFxSpot(
                deal(Side.BUY, "1.08540000", "1085400.00", "200.00", "SVC-2026-331"));
        assertThat(lines).extracting(JournalEntryEntity::getDc, JournalEntryEntity::getAccountCode,
                JournalEntryEntity::getCurrency, e -> e.getAmount().toPlainString())
                .containsExactly(
                        tuple("D", "1801", "EUR", "1000000.00"),
                        tuple("C", "2101", "EUR", "1000000.00"),
                        tuple("D", "2101", "USD", "1085400.00"),
                        tuple("C", "1801", "USD", "1085200.00"),
                        tuple("C", "6011", "USD", "200.00"));
        assertThat(lines).extracting(JournalEntryEntity::getLineNo).containsExactly(1, 2, 3, 4, 5);
        assertThat(lines).allSatisfy(e -> {
            assertThat(e.getMemo()).contains("SVC-2026-331").isEqualTo("FX-2026-000001 · SVC-2026-331");
            assertThat(e.getEntryDate()).isEqualTo(LocalDate.of(2026, 11, 11));
            assertThat(e.getDealNo()).isEqualTo("FX-2026-000001");
            assertThat(e.getAccountName()).isEqualTo("acct");
        });
    }

    @Test
    void sellJournalMirrors() {
        List<JournalEntryEntity> lines = service.postFxSpot(deal(Side.SELL, "1.08460000", "1084600.00", "200.00", null));
        assertThat(lines).extracting(JournalEntryEntity::getDc, JournalEntryEntity::getAccountCode,
                JournalEntryEntity::getCurrency, e -> e.getAmount().toPlainString())
                .containsExactly(
                        tuple("D", "2101", "EUR", "1000000.00"),
                        tuple("C", "1801", "EUR", "1000000.00"),
                        tuple("D", "1801", "USD", "1084800.00"),
                        tuple("C", "2101", "USD", "1084600.00"),
                        tuple("C", "6011", "USD", "200.00"));
        assertThat(lines.get(0).getMemo()).isEqualTo("FX-2026-000001");
    }

    @Test
    void nonUsdPairBuyBalancesPerCurrency() {
        DealEntity d = deal(Side.BUY, "476.00000000", "476000000.00", "400000.00", null);
        d.setPair("USD/KZT");
        d.setBaseCcy("USD");
        d.setTermCcy("KZT");
        List<JournalEntryEntity> lines = service.postFxSpot(d);
        assertThat(lines).extracting(JournalEntryEntity::getCurrency).containsExactly("USD", "USD", "KZT", "KZT", "KZT");
        assertThat(lines.get(3).getAmount()).isEqualByComparingTo("475600000.00");
    }

    @Test
    void zeroSpreadIncomeLineIsOmitted() {
        List<JournalEntryEntity> lines = service.postFxSpot(deal(Side.BUY, "1.08520000", "1085200.00", "0.00", null));
        assertThat(lines).extracting(JournalEntryEntity::getAccountCode).containsExactly("1801", "2101", "2101", "1801");
        assertThat(lines).extracting(JournalEntryEntity::getLineNo).containsExactly(1, 2, 3, 4);
        assertThat(lines).allSatisfy(e -> assertThat(e.getAmount().signum()).isPositive());
    }

    @Test
    void negativeAmountIsRejected() {
        assertThatThrownBy(() -> service.postFxSpot(deal(Side.BUY, "1.08520000", "1085200.00", "-1.00", null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("不得为负");
    }

    @Test
    void unbalancedJournalIsRejected() {
        LocalDate day = LocalDate.of(2026, 11, 11);
        List<JournalEntryEntity> bad = List.of(
                new JournalEntryEntity("X", 1, day, "1801", "a", "EUR", "D", new BigDecimal("1.00"), null),
                new JournalEntryEntity("X", 2, day, "2101", "a", "EUR", "C", new BigDecimal("0.99"), null));
        assertThatThrownBy(() -> AccountingService.assertBalanced(bad))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("EUR");
    }
}
