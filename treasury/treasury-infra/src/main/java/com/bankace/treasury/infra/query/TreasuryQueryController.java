package com.bankace.treasury.infra.query;

import com.bankace.common.error.BusinessException;
import com.bankace.common.error.CommonErrorCode;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.treasury.application.contracts.ContractService;
import com.bankace.treasury.application.limits.LimitService;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.contracts.PurposeContract;
import com.bankace.treasury.infra.accounting.JournalEntryEntity;
import com.bankace.treasury.infra.accounting.JournalEntryRepository;
import com.bankace.treasury.infra.accounting.LedgerQueryService;
import com.bankace.treasury.infra.clearing.MtMessageRepository;
import com.bankace.treasury.infra.clearing.PositionRepository;
import com.bankace.treasury.infra.trading.DealAuditRepository;
import com.bankace.treasury.infra.trading.DealEntity;
import com.bankace.treasury.infra.trading.DealRepository;
import com.bankace.treasury.infra.trading.DealStatus;
import com.bankace.treasury.infra.trading.DealView;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 只读查询：全部以 dealNo 贯穿，支持 总账科目 → 分录 → 成交 的下钻。 */
@RestController
@Transactional(readOnly = true)
public class TreasuryQueryController {
    static final int MAX_SIZE = 200;
    static final int DEFAULT_SIZE = 50;

    private final DealRepository deals;
    private final DealAuditRepository audits;
    private final JournalEntryRepository journal;
    private final LedgerQueryService ledger;
    private final PositionRepository positions;
    private final ReferenceDataService refdata;
    private final LimitService limits;
    private final MtMessageRepository mtMessages;
    private final ContractService contracts;

    public TreasuryQueryController(DealRepository deals, DealAuditRepository audits, JournalEntryRepository journal,
            LedgerQueryService ledger, PositionRepository positions, ReferenceDataService refdata,
            LimitService limits, MtMessageRepository mtMessages, ContractService contracts) {
        this.deals = deals;
        this.audits = audits;
        this.journal = journal;
        this.ledger = ledger;
        this.positions = positions;
        this.refdata = refdata;
        this.limits = limits;
        this.mtMessages = mtMessages;
        this.contracts = contracts;
    }

    static Pageable page(Integer page, Integer size, Sort sort) {
        int p = page == null ? 0 : page;
        int s = size == null ? DEFAULT_SIZE : size;
        if (p < 0) throw new BusinessException(CommonErrorCode.VALIDATION, "page 不能为负数");
        if (s < 1 || s > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION, "size 必须在 1.." + MAX_SIZE + " 之间");
        }
        return PageRequest.of(p, s, sort);
    }

    // ---- deals ---------------------------------------------------------------------------------

    /** 列表不带审计轨迹（audit 为空），详情接口才带；按创建时间倒序，分页 size 上限 200。 */
    @GetMapping("/deals")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<DealView> listDeals(@RequestParam(required = false) DealStatus status,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        Pageable p = page(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("dealNo")));
        List<DealEntity> rows = status == null ? deals.findPage(p) : deals.findByStatus(status, p);
        return rows.stream().map(d -> DealView.of(d, List.of())).toList();
    }

    @GetMapping("/deals/{dealNo}")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public DealView getDeal(@PathVariable String dealNo) {
        DealEntity d = deals.findById(dealNo).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.DEAL_NOT_FOUND, "成交不存在: " + dealNo));
        return DealView.of(d, audits.findByDealNoOrderByIdAsc(dealNo));
    }

    // ---- accounting ----------------------------------------------------------------------------

    public record JournalLine(String dealNo, int lineNo, LocalDate entryDate, String accountCode, String accountName,
            String currency, String dc, BigDecimal amount, String memo) {
        static JournalLine of(JournalEntryEntity j) {
            return new JournalLine(j.getDealNo(), j.getLineNo(), j.getEntryDate(), j.getAccountCode(),
                    j.getAccountName(), j.getCurrency(), j.getDc(), j.getAmount(), j.getMemo());
        }
    }

    @GetMapping("/journal-entries")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<JournalLine> journalEntries(@RequestParam(required = false) String dealNo,
            @RequestParam(required = false) String account, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pageable p = page(page, size, Sort.by("dealNo", "lineNo", "id"));
        var rows = dealNo != null && account != null ? journal.findByDealNoAndAccountCode(dealNo, account, p)
                : dealNo != null ? journal.findByDealNo(dealNo, p)
                : account != null ? journal.findByAccountCode(account, p)
                : journal.findAll(p);
        return rows.stream().map(JournalLine::of).toList();
    }

    @GetMapping("/ledger/accounts")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<LedgerQueryService.AccountBalance> ledgerAccounts() {
        return ledger.accounts();
    }

    @GetMapping("/ledger/accounts/{code}/{ccy}/deals")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<LedgerQueryService.AccountDealLine> ledgerDeals(@PathVariable String code, @PathVariable String ccy,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return ledger.deals(code, ccy, page(page, size, Sort.by("dealNo", "lineNo", "id")));
    }

    // ---- clearing / limits / contracts ---------------------------------------------------------

    public record PositionView(String currency, BigDecimal amount) {}

    @GetMapping("/positions")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<PositionView> positions() {
        return positions.findAll(Sort.by("currency")).stream()
                .map(x -> new PositionView(x.getCurrency(), x.getAmount())).toList();
    }

    public record NostroView(String currency, String correspondent, String accountNo, BigDecimal balance) {}

    @GetMapping("/nostro")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<NostroView> nostro() {
        return refdata.nostroAccounts().stream()
                .map(n -> new NostroView(n.currency(), n.correspondent(), n.accountNo(), n.balance()))
                .toList();
    }

    public record LimitView(String level, String refKey, String name, BigDecimal limit, BigDecimal used,
            BigDecimal ratio) {}

    @GetMapping("/limits")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<LimitView> limits() {
        return limits.listAll().stream().map(l -> {
            BigDecimal ratio = l.limitAmount().signum() == 0 ? BigDecimal.ZERO.setScale(2)
                    : l.usedAmount().multiply(BigDecimal.valueOf(100))
                            .divide(l.limitAmount(), 2, RoundingMode.HALF_UP);
            return new LimitView(l.level().name(), l.refKey(), l.name(), l.limitAmount(),
                    l.usedAmount(), ratio);
        }).toList();
    }

    public record MtMessageView(String ref, String dealNo, String msgType, String status, String body,
            Instant createdAt) {}

    @GetMapping("/mt-messages")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<MtMessageView> mtMessages(@RequestParam(required = false) String dealNo,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        Pageable p = page(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("ref")));
        var rows = dealNo == null ? mtMessages.findAll(p).getContent() : mtMessages.findByDealNo(dealNo, p);
        return rows.stream().map(m -> new MtMessageView(m.getRef(), m.getDealNo(), m.getMsgType(), m.getStatus(),
                m.getBody(), m.getCreatedAt())).toList();
    }

    public record ContractView(String contractNo, String counterpartyCode, String purposeCode, String purposeName,
            String status, BigDecimal amountUsd, BigDecimal usedUsd, BigDecimal availableUsd, List<String> dealNos) {}

    @GetMapping("/contracts")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<ContractView> contracts() {
        return contracts.listWithDeals().stream().map(cd -> {
            PurposeContract c = cd.contract();
            return new ContractView(c.contractNo(), c.counterpartyCode(), c.purposeCode(), c.purposeName(),
                    c.status(), c.amountUsd(), c.usedUsd(), c.available(), cd.dealNos());
        }).toList();
    }
}
