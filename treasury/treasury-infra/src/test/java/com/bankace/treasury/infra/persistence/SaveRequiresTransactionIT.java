package com.bankace.treasury.infra.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.treasury.AbstractTreasuryIT;
import com.bankace.treasury.application.port.ContractRepository;
import com.bankace.treasury.application.port.CounterpartyBalanceRepository;
import com.bankace.treasury.application.port.DealRepository;
import com.bankace.treasury.application.port.LimitRepository;
import com.bankace.treasury.application.port.NostroAccountRepository;
import com.bankace.treasury.application.port.PositionRepository;
import com.bankace.treasury.domain.clearing.Position;
import com.bankace.treasury.domain.contracts.PurposeContract;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealStatus;
import com.bankace.treasury.domain.limits.LimitLevel;
import com.bankace.treasury.domain.limits.LimitLine;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.CounterpartyBalance;
import com.bankace.treasury.domain.refdata.NostroAccount;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * "先读托管实体再改写"的仓储 save 只能在事务内调用：事务外调用立即失败（MANDATORY），而不是改了游离实体后静默丢失写入。
 */
class SaveRequiresTransactionIT extends AbstractTreasuryIT {
    @Autowired NostroAccountRepository nostros;
    @Autowired LimitRepository limits;
    @Autowired ContractRepository contracts;
    @Autowired CounterpartyBalanceRepository balances;
    @Autowired PositionRepository positions;
    @Autowired DealRepository deals;
    @Autowired JdbcTemplate jdbc;

    static void mustFailOutsideTx(Executable save) {
        assertThatThrownBy(save::execute).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void reloadThenWriteSavesFailFastOutsideTransaction() {
        String nostroBefore = jdbc.queryForObject(
                "SELECT balance::text FROM treasury.nostro_account WHERE currency = 'USD'", String.class);

        mustFailOutsideTx(() -> nostros.save(new NostroAccount("USD", "x", "x", new BigDecimal("1"))));
        mustFailOutsideTx(() -> limits.save(new LimitLine(1L, LimitLevel.GROUP, "FX_ALL", "x", BigDecimal.TEN,
                BigDecimal.ONE)));
        mustFailOutsideTx(() -> contracts.save(new PurposeContract("SVC-2026-331", "CITI_FX", "P", "x", "VERIFIED",
                BigDecimal.TEN, BigDecimal.ONE)));
        mustFailOutsideTx(() -> balances.save(new CounterpartyBalance("CITI_FX", "USD", BigDecimal.ONE)));
        mustFailOutsideTx(() -> positions.save(new Position("USD", BigDecimal.ONE)));
        mustFailOutsideTx(() -> deals.save(Deal.restore("FX-2026-0", "SPOT",
                new QuoteTerms("EUR/USD", Side.BUY, BigDecimal.ONE, SpreadMethod.PIPS, BigDecimal.ONE, "CITI_FX",
                        LocalDate.of(2026, 11, 13), null),
                new PricingResult(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ONE,
                        BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE),
                "EUR", "USD", LocalDate.of(2026, 11, 11), "FX-SPOT", null, "NOT_PERFORMED", DealStatus.ACTIVE,
                "U-1", "a", "U-2", "b", Instant.now(), null, Instant.now())));

        assertThat(jdbc.queryForObject("SELECT balance::text FROM treasury.nostro_account WHERE currency = 'USD'",
                String.class)).isEqualTo(nostroBefore);
    }
}
