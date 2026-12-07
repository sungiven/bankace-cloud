package com.bankace.treasury.infra.accounting;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 总账只读视图：由 journal_entry 聚合，支持从科目下钻到成交。 */
@Service
@Transactional(readOnly = true)
public class LedgerQueryService {
    private final JournalEntryRepository journal;

    public LedgerQueryService(JournalEntryRepository journal) {
        this.journal = journal;
    }

    public record AccountBalance(String accountCode, String accountName, String currency, BigDecimal debit,
            BigDecimal credit, BigDecimal net) {}

    public record AccountDealLine(String dealNo, String dc, BigDecimal amount) {}

    public List<AccountBalance> accounts() {
        return journal.totalsByAccount().stream().map(t -> new AccountBalance(t.getAccountCode(), t.getAccountName(),
                t.getCurrency(), t.getDebit(), t.getCredit(), t.getDebit().subtract(t.getCredit()))).toList();
    }

    public List<AccountDealLine> deals(String code, String ccy, Pageable p) {
        return journal.dealsOf(code, ccy, p).stream()
                .map(d -> new AccountDealLine(d.getDealNo(), d.getDc(), d.getAmount())).toList();
    }
}
