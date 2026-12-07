package com.bankace.treasury.application.accounting;

import com.bankace.treasury.application.port.GlAccountRepository;
import com.bankace.treasury.application.port.JournalEntryRepository;
import com.bankace.treasury.application.port.TreasuryParameters;
import com.bankace.treasury.domain.accounting.FxSpotJournal;
import com.bankace.treasury.domain.accounting.JournalEntry;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.refdata.GlAccount;
import java.util.List;
import org.springframework.stereotype.Service;

/** 即期外汇记账：按 {@link FxSpotJournal} 生成分录（记账日 = 当前业务日）并写入。 */
@Service
public class AccountingService {
    private final JournalEntryRepository journal;
    private final GlAccountRepository gl;
    private final TreasuryParameters params;

    public AccountingService(JournalEntryRepository journal, GlAccountRepository gl, TreasuryParameters params) {
        this.journal = journal;
        this.gl = gl;
        this.params = params;
    }

    /** 生成并写入分录；写入前断言每币种借=贷。须在调用方事务内。 */
    public List<JournalEntry> postFxSpot(Deal d) {
        List<JournalEntry> lines = FxSpotJournal.build(d, params.businessDate(),
                (code, ccy) -> gl.find(code, ccy).map(GlAccount::name));
        return journal.saveAll(lines);
    }
}
