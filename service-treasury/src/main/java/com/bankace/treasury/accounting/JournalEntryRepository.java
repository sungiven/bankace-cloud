package com.bankace.treasury.accounting;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JournalEntryRepository extends JpaRepository<JournalEntryEntity, Long> {
    List<JournalEntryEntity> findByDealNoOrderByLineNoAsc(String dealNo);

    Page<JournalEntryEntity> findByDealNo(String dealNo, Pageable p);

    Page<JournalEntryEntity> findByAccountCode(String accountCode, Pageable p);

    Page<JournalEntryEntity> findByDealNoAndAccountCode(String dealNo, String accountCode, Pageable p);

    @Query("select j.accountCode as accountCode, j.accountName as accountName, j.currency as currency, "
            + "coalesce(sum(case when j.dc = 'D' then j.amount else 0 end), 0) as debit, "
            + "coalesce(sum(case when j.dc = 'C' then j.amount else 0 end), 0) as credit "
            + "from JournalEntryEntity j group by j.accountCode, j.accountName, j.currency "
            + "order by j.accountCode, j.currency")
    List<AccountTotals> totalsByAccount();

    @Query("select j.dealNo as dealNo, j.dc as dc, j.amount as amount from JournalEntryEntity j "
            + "where j.accountCode = :code and j.currency = :ccy order by j.dealNo, j.lineNo")
    List<AccountDeal> dealsOf(@Param("code") String code, @Param("ccy") String ccy);

    interface AccountTotals {
        String getAccountCode();
        String getAccountName();
        String getCurrency();
        BigDecimal getDebit();
        BigDecimal getCredit();
    }

    interface AccountDeal {
        String getDealNo();
        String getDc();
        BigDecimal getAmount();
    }
}
