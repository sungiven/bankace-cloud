package com.bankace.treasury.application.port;

import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.domain.accounting.JournalEntry;
import java.math.BigDecimal;
import java.util.List;

/** 出站端口：会计分录（写入 + 总账只读聚合）。 */
public interface JournalEntryRepository {
    /** 写入分录并按原顺序返回（须在调用方事务内）。 */
    List<JournalEntry> saveAll(List<JournalEntry> lines);

    /** 按 成交号、行号 排序分页；dealNo / accountCode 为空不过滤。 */
    List<JournalEntry> search(String dealNo, String accountCode, PageQuery page);

    /** 按 科目、科目名、币种 汇总借贷，按科目、币种排序。 */
    List<AccountTotals> totalsByAccount();

    /** 某科目 + 币种下的分录（成交号、借贷、金额），按 成交号、行号 排序分页。 */
    List<AccountDealRow> dealsOf(String accountCode, String currency, PageQuery page);

    record AccountTotals(String accountCode, String accountName, String currency, BigDecimal debit,
            BigDecimal credit) {}

    record AccountDealRow(String dealNo, String dc, BigDecimal amount) {}
}
