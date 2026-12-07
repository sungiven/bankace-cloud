package com.bankace.treasury.application.query;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.application.deal.DealDetails;
import com.bankace.treasury.application.port.DealAuditRepository;
import com.bankace.treasury.application.port.DealRepository;
import com.bankace.treasury.application.port.JournalEntryRepository;
import com.bankace.treasury.application.port.MtMessageRepository;
import com.bankace.treasury.application.port.PositionRepository;
import com.bankace.treasury.domain.accounting.JournalEntry;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.clearing.MtMessage;
import com.bankace.treasury.domain.clearing.Position;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealStatus;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 只读查询：成交、分录、头寸、报文（均以 dealNo 贯穿，支持 总账科目 → 分录 → 成交 的下钻）。 */
@Service
@Transactional(readOnly = true)
public class TreasuryQueryService {
    private final DealRepository deals;
    private final DealAuditRepository audits;
    private final JournalEntryRepository journal;
    private final PositionRepository positions;
    private final MtMessageRepository mtMessages;

    public TreasuryQueryService(DealRepository deals, DealAuditRepository audits, JournalEntryRepository journal,
            PositionRepository positions, MtMessageRepository mtMessages) {
        this.deals = deals;
        this.audits = audits;
        this.journal = journal;
        this.positions = positions;
        this.mtMessages = mtMessages;
    }

    /** 按创建时间倒序；status 为空不过滤。 */
    public List<Deal> deals(DealStatus status, PageQuery page) {
        return deals.search(status, page);
    }

    /** 成交详情（含审计轨迹）；不存在 → TRE-4041。 */
    public DealDetails deal(String dealNo) {
        Deal d = deals.findById(dealNo).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.DEAL_NOT_FOUND, "成交不存在: " + dealNo));
        return new DealDetails(d, audits.findByDealNo(dealNo));
    }

    public List<JournalEntry> journalEntries(String dealNo, String accountCode, PageQuery page) {
        return journal.search(dealNo, accountCode, page);
    }

    public List<Position> positions() {
        return positions.findAllOrderByCurrency();
    }

    public List<MtMessage> mtMessages(String dealNo, PageQuery page) {
        return mtMessages.search(dealNo, page);
    }
}
