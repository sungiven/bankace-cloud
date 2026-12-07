package com.bankace.treasury.infra.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(schema = "treasury", name = "journal_entry")
public class JournalEntryEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String dealNo;
    private int lineNo;
    private LocalDate entryDate;
    private String accountCode;
    private String accountName;
    private String currency;
    private String dc;
    private BigDecimal amount;
    private String memo;

    protected JournalEntryEntity() {}

    public JournalEntryEntity(String dealNo, int lineNo, LocalDate entryDate, String accountCode, String accountName,
            String currency, String dc, BigDecimal amount, String memo) {
        this.dealNo = dealNo;
        this.lineNo = lineNo;
        this.entryDate = entryDate;
        this.accountCode = accountCode;
        this.accountName = accountName;
        this.currency = currency;
        this.dc = dc;
        this.amount = amount;
        this.memo = memo;
    }

    public Long getId() { return id; }
    public String getDealNo() { return dealNo; }
    public int getLineNo() { return lineNo; }
    public LocalDate getEntryDate() { return entryDate; }
    public String getAccountCode() { return accountCode; }
    public String getAccountName() { return accountName; }
    public String getCurrency() { return currency; }
    public String getDc() { return dc; }
    public BigDecimal getAmount() { return amount; }
    public String getMemo() { return memo; }
}
