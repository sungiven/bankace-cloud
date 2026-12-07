package com.bankace.compliance.domain.rule;

import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

final class RuleTestSupport {
    static final LocalDate D1 = LocalDate.of(2026, 12, 1);
    private static long seq = 0;

    private RuleTestSupport() {}

    static LocalDate day(int n) { return D1.plusDays(n - 1L); }

    static TxnFacts txn(LocalDate date, String usd) { return txn(date, usd, usd); }

    static TxnFacts txn(LocalDate date, String usd, String notional) {
        long id = ++seq;
        return new TxnFacts(id, "DEAL-" + id, "CP-1", date, new BigDecimal(notional), new BigDecimal(usd));
    }

    /** 内存上下文：stored 含当前笔。 */
    static RuleContext ctx(TxnFacts current, List<TxnFacts> stored) {
        List<TxnFacts> all = new ArrayList<>(stored);
        if (!all.contains(current)) all.add(current);
        return new RuleContext() {
            public TxnFacts current() { return current; }
            public List<TxnFacts> subjectTxnsBetween(LocalDate from, LocalDate to) {
                return all.stream().filter(t -> !t.tradeDate().isBefore(from) && !t.tradeDate().isAfter(to)).toList();
            }
        };
    }
}
