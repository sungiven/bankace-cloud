package com.bankace.treasury.infra.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.treasury.AbstractTreasuryIT;
import com.bankace.treasury.infra.TreasuryProperties;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class SeedDataIT extends AbstractTreasuryIT {
    @Autowired JdbcTemplate jdbc;
    @Autowired TreasuryProperties props;
    @Autowired CurrencyJpaRepository currencies;
    @Autowired CurrencyPairJpaRepository pairs;
    @Autowired CounterpartyBalanceJpaRepository balances;
    @Autowired NostroAccountJpaRepository nostros;

    @Test
    void seedLimitsMatchSpec() {
        assertThat(limit("COUNTERPARTY", "CITI_FX", "used_amount")).isEqualByComparingTo("2400000");
        assertThat(limit("COUNTERPARTY", "CITI_FX", "limit_amount")).isEqualByComparingTo("8000000");
        assertThat(limit("GROUP", "FX_ALL", "used_amount")).isEqualByComparingTo("9200000");
        assertThat(jdbc.queryForObject("select count(*) from treasury.limit_line", Integer.class)).isEqualTo(7);
    }

    @Test
    void journalEntryConstraintsExist() {
        assertThat(jdbc.queryForList(
                "select conname from pg_constraint where conrelid = 'treasury.journal_entry'::regclass", String.class))
                .contains("ck_journal_entry_amount_positive", "uq_journal_entry_deal_line");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "insert into treasury.journal_entry (deal_no, line_no, entry_date, account_code, account_name, currency, dc, amount) "
                        + "values ('NO-SUCH', 1, date '2026-11-11', '6011', 'x', 'USD', 'C', 0)"))
                .hasMessageContaining("ck_journal_entry_amount_positive");
    }

    @Test
    void seedRefdataMatchesSpec() {
        assertThat(currencies.count()).isEqualTo(5);
        assertThat(currencies.findById("KZT").orElseThrow().getUsdPer()).isEqualByComparingTo("0.0021044");
        assertThat(pairs.findById("USD/KZT").orElseThrow().getOneSidePips()).isEqualTo(20);
        assertThat(pairs.findById("USD/KZT").orElseThrow().getMid()).isEqualByComparingTo("475.20");
        assertThat(balances.findAll()).hasSize(5);
        assertThat(nostros.findById("KZT").orElseThrow().getBalance()).isEqualByComparingTo("5000000000");
        assertThat(jdbc.queryForObject("select count(*) from treasury.gl_account", Integer.class)).isEqualTo(13);
        assertThat(jdbc.queryForObject("select used_usd from treasury.purpose_contract where contract_no='SVC-2026-331'",
                BigDecimal.class)).isEqualByComparingTo("0");
    }

    @Test
    void propertiesBound() {
        assertThat(props.getBusinessDate()).hasToString("2026-11-11");
        assertThat(props.getOwnBic()).isEqualTo("BKACKZKA");
        assertThat(props.getBaseCurrency()).isEqualTo("USD");
        assertThat(props.getContractThresholdUsd()).isEqualByComparingTo("50000");
    }

    private BigDecimal limit(String level, String key, String col) {
        return jdbc.queryForObject("select " + col + " from treasury.limit_line where level=? and ref_key=?",
                BigDecimal.class, level, key);
    }
}
