package com.bankace.treasury;

import org.springframework.jdbc.core.JdbcTemplate;

/** 把批准级联会改动的行恢复为 V3 种子值（共享 Testcontainers 库，供会记账成交的 IT 使用）。 */
public final class SeedReset {
    private SeedReset() {}

    public static void reset(JdbcTemplate jdbc) {
        jdbc.update("UPDATE treasury.limit_line SET limit_amount = s.l, used_amount = s.u FROM (VALUES "
                + "('GROUP','FX_ALL',30000000,9200000),('COUNTERPARTY','CITI_FX',8000000,2400000),"
                + "('COUNTERPARTY','JPM_LDN',6000000,5100000),('PRODUCT','SPOT',12000000,3200000),"
                + "('PRODUCT','FORWARD',10000000,4600000),('PRODUCT','SWAP',8000000,2100000),"
                + "('TENOR','FWD_1Y_PLUS',5000000,1200000)) s(lv, rk, l, u) "
                + "WHERE limit_line.level = s.lv AND limit_line.ref_key = s.rk");
        jdbc.update("DELETE FROM treasury.counterparty_balance");
        jdbc.update("INSERT INTO treasury.counterparty_balance (counterparty_code, currency, balance) VALUES "
                + "('CITI_FX','USD',5000000),('CITI_FX','EUR',2000000),('JPM_LDN','USD',10000000),"
                + "('JPM_LDN','EUR',5000000),('JPM_LDN','GBP',3000000)");
        jdbc.update("UPDATE treasury.nostro_account SET balance = s.b FROM (VALUES ('USD',50000000),('EUR',20000000),"
                + "('GBP',10000000),('CNY',50000000),('KZT',5000000000)) s(c, b) WHERE nostro_account.currency = s.c");
        jdbc.update("UPDATE treasury.purpose_contract SET used_usd = 0 WHERE contract_no = 'SVC-2026-331'");
        jdbc.update("DELETE FROM treasury.position");
    }
}
