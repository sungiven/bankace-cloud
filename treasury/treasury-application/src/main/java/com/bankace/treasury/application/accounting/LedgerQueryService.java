package com.bankace.treasury.application.accounting;

import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.application.port.JournalEntryRepository;
import java.math.BigDecimal;
import java.util.List;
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
        return journal.totalsByAccount().stream().map(t -> new AccountBalance(t.accountCode(), t.accountName(),
                t.currency(), t.debit(), t.credit(), t.debit().subtract(t.credit()))).toList();
    }

    public List<AccountDealLine> deals(String code, String ccy, PageQuery page) {
        return journal.dealsOf(code, ccy, page).stream()
                .map(d -> new AccountDealLine(d.dealNo(), d.dc(), d.amount())).toList();
    }
}
