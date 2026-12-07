package com.bankace.treasury.infra.web;

import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.treasury.application.PageQuery;
import com.bankace.treasury.application.accounting.LedgerQueryService;
import com.bankace.treasury.application.contracts.ContractService;
import com.bankace.treasury.application.limits.LimitService;
import com.bankace.treasury.application.query.TreasuryQueryService;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.accounting.JournalEntry;
import com.bankace.treasury.domain.contracts.PurposeContract;
import com.bankace.treasury.domain.deal.DealStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 只读查询：全部以 dealNo 贯穿，支持 总账科目 → 分录 → 成交 的下钻。分页 size 上限 200（{@link PageQuery}）。 */
@RestController
@Transactional(readOnly = true)
public class TreasuryQueryController {
    private final TreasuryQueryService query;
    private final LedgerQueryService ledger;
    private final ReferenceDataService refdata;
    private final LimitService limits;
    private final ContractService contracts;

    public TreasuryQueryController(TreasuryQueryService query, LedgerQueryService ledger,
            ReferenceDataService refdata, LimitService limits, ContractService contracts) {
        this.query = query;
        this.ledger = ledger;
        this.refdata = refdata;
        this.limits = limits;
        this.contracts = contracts;
    }

    // ---- deals ---------------------------------------------------------------------------------

    /** 列表不带审计轨迹（audit 为空），详情接口才带；按创建时间倒序，分页 size 上限 200。 */
    @GetMapping("/deals")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<DealView> listDeals(@RequestParam(required = false) DealStatus status,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return query.deals(status, PageQuery.of(page, size)).stream().map(d -> DealView.of(d, List.of())).toList();
    }

    @GetMapping("/deals/{dealNo}")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public DealView getDeal(@PathVariable String dealNo) {
        return DealView.of(query.deal(dealNo));
    }

    // ---- accounting ----------------------------------------------------------------------------

    public record JournalLine(String dealNo, int lineNo, LocalDate entryDate, String accountCode, String accountName,
            String currency, String dc, BigDecimal amount, String memo) {
        static JournalLine of(JournalEntry j) {
            return new JournalLine(j.dealNo(), j.lineNo(), j.entryDate(), j.accountCode(), j.accountName(),
                    j.currency(), j.dc(), j.amount(), j.memo());
        }
    }

    @GetMapping("/journal-entries")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<JournalLine> journalEntries(@RequestParam(required = false) String dealNo,
            @RequestParam(required = false) String account, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return query.journalEntries(dealNo, account, PageQuery.of(page, size)).stream().map(JournalLine::of).toList();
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
        return ledger.deals(code, ccy, PageQuery.of(page, size));
    }

    // ---- clearing / limits / contracts ---------------------------------------------------------

    public record PositionView(String currency, BigDecimal amount) {}

    @GetMapping("/positions")
    @RequirePermission(module = Module.TREASURY, level = PermissionLevel.VIEW)
    public List<PositionView> positions() {
        return query.positions().stream().map(x -> new PositionView(x.currency(), x.amount())).toList();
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
        return query.mtMessages(dealNo, PageQuery.of(page, size)).stream()
                .map(m -> new MtMessageView(m.ref(), m.dealNo(), m.msgType(), m.status(), m.body(), m.createdAt()))
                .toList();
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
