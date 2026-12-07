package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.application.port.JournalEntryRepository;
import com.bankace.treasury.domain.accounting.JournalEntry;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

/** 会计分录的 JPA 实现（写入 + 总账聚合）。 */
@Repository
class JournalEntryRepositoryAdapter implements JournalEntryRepository {
    private static final Sort LINE_ORDER = Sort.by("dealNo", "lineNo", "id");

    private final JournalEntryJpaRepository jpa;

    JournalEntryRepositoryAdapter(JournalEntryJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public List<JournalEntry> saveAll(List<JournalEntry> lines) {
        List<JournalEntryEntity> rows = lines.stream()
                .map(l -> new JournalEntryEntity(l.dealNo(), l.lineNo(), l.entryDate(), l.accountCode(),
                        l.accountName(), l.currency(), l.dc(), l.amount(), l.memo()))
                .toList();
        return jpa.saveAll(rows).stream().map(JournalEntryRepositoryAdapter::toDomain).toList();
    }

    @Override
    public List<JournalEntry> search(String dealNo, String accountCode, PageQuery page) {
        Pageable p = PageRequest.of(page.page(), page.size(), LINE_ORDER);
        var rows = dealNo != null && accountCode != null ? jpa.findByDealNoAndAccountCode(dealNo, accountCode, p)
                : dealNo != null ? jpa.findByDealNo(dealNo, p)
                : accountCode != null ? jpa.findByAccountCode(accountCode, p)
                : jpa.findAll(p);
        return rows.stream().map(JournalEntryRepositoryAdapter::toDomain).toList();
    }

    @Override
    public List<AccountTotals> totalsByAccount() {
        return jpa.totalsByAccount().stream().map(t -> new AccountTotals(t.getAccountCode(), t.getAccountName(),
                t.getCurrency(), t.getDebit(), t.getCredit())).toList();
    }

    @Override
    public List<AccountDealRow> dealsOf(String accountCode, String currency, PageQuery page) {
        return jpa.dealsOf(accountCode, currency, PageRequest.of(page.page(), page.size(), LINE_ORDER)).stream()
                .map(d -> new AccountDealRow(d.getDealNo(), d.getDc(), d.getAmount())).toList();
    }

    private static JournalEntry toDomain(JournalEntryEntity j) {
        return new JournalEntry(j.getDealNo(), j.getLineNo(), j.getEntryDate(), j.getAccountCode(),
                j.getAccountName(), j.getCurrency(), j.getDc(), j.getAmount(), j.getMemo());
    }
}
