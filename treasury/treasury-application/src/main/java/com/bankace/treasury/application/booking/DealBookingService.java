package com.bankace.treasury.application.booking;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.CurrentUser;
import com.bankace.treasury.application.accounting.AccountingService;
import com.bankace.treasury.application.check.PreTradeChecker;
import com.bankace.treasury.application.clearing.NostroService;
import com.bankace.treasury.application.clearing.PositionService;
import com.bankace.treasury.application.contracts.ContractService;
import com.bankace.treasury.application.deal.DealActors;
import com.bankace.treasury.application.limits.LimitService;
import com.bankace.treasury.application.port.DealAuditRepository;
import com.bankace.treasury.application.port.DealEventPort;
import com.bankace.treasury.application.port.DealRepository;
import com.bankace.treasury.application.port.MtMessageRepository;
import com.bankace.treasury.application.port.TreasuryParameters;
import com.bankace.treasury.application.refdata.CounterpartyBalanceService;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.accounting.JournalEntry;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.clearing.Mt300Builder;
import com.bankace.treasury.domain.clearing.MtMessage;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealActor;
import com.bankace.treasury.domain.deal.DealAudit;
import com.bankace.treasury.domain.limits.LimitKey;
import com.bankace.treasury.domain.refdata.Counterparty;
import com.bankace.treasury.domain.refdata.FxSettlement;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 复核批准与成交联动（spec §5.3 / §5.6.4）：一个本地事务内完成 限额 → 分录 → 头寸 → 对手余额 → Nostro → MT300
 * → 合同回填 → 成交 ACTIVE + 审计 → 成交事件（{@link DealEventPort#booked}）。任一步抛异常（含 BusinessException，
 * 属 RuntimeException，默认回滚规则即回滚）则整体回滚，成交保持 PENDING_REVIEW。
 *
 * <p>全局加锁顺序（防死锁，所有批准一致）：deal 行 → limit_line（id 升序）→ counterparty_balance（币种升序）
 * → nostro_account（币种升序）→ position（币种升序）→ purpose_contract。所有锁在复检之前一次取齐，
 * 因此复检读到的是加锁后的最新值（持久化上下文中的实体均在锁下首次加载），并发批准不会基于旧值共同超占；
 * 各实体 @Version 仍作兜底。
 */
@Service
public class DealBookingService {
    private final DealRepository deals;
    private final DealAuditRepository audits;
    private final PreTradeChecker checker;
    private final LimitService limits;
    private final AccountingService accounting;
    private final PositionService positions;
    private final CounterpartyBalanceService balances;
    private final NostroService nostros;
    private final Mt300Builder mt300;
    private final MtMessageRepository mtMessages;
    private final ContractService contracts;
    private final ReferenceDataService refdata;
    private final DealEventPort events;
    private final TreasuryParameters params;

    public DealBookingService(DealRepository deals, DealAuditRepository audits, PreTradeChecker checker,
            LimitService limits, AccountingService accounting, PositionService positions,
            CounterpartyBalanceService balances, NostroService nostros, Mt300Builder mt300,
            MtMessageRepository mtMessages, ContractService contracts, ReferenceDataService refdata,
            DealEventPort events, TreasuryParameters params) {
        this.deals = deals;
        this.audits = audits;
        this.checker = checker;
        this.limits = limits;
        this.accounting = accounting;
        this.positions = positions;
        this.balances = balances;
        this.nostros = nostros;
        this.mt300 = mt300;
        this.mtMessages = mtMessages;
        this.contracts = contracts;
        this.refdata = refdata;
        this.events = events;
        this.params = params;
    }

    @Transactional
    public BookingResult approve(String dealNo, String comment, CurrentUser user) {
        Deal d = deals.findForUpdate(dealNo).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.DEAL_NOT_FOUND, "成交不存在: " + dealNo));
        DealActor approver = DealActors.of(user);
        d.ensureApprovableBy(approver.userId());

        // 1) 按全局顺序取齐行锁
        List<LimitKey> keys = LimitKey.spotKeys(d.counterpartyCode());
        limits.lock(keys);
        FxSettlement settlement = d.settlement();
        balances.lock(settlement);
        nostros.lock(d);
        positions.lock(d);
        if (d.contractNo() != null) contracts.lock(d.contractNo());

        // 2) 锁下复检硬拦截（不含报价时效）：以成交落库的要素与价格重跑
        List<CheckResult> blocks = checker.checkForApproval(d.terms(), d.pricing());
        if (!blocks.isEmpty()) {
            throw new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "批准复检未通过", blocks);
        }

        // 3) 级联
        limits.consume(dealNo, keys, d.usdEquivalent());
        List<JournalEntry> journal = accounting.postFxSpot(d);
        positions.apply(d);
        balances.apply(settlement);
        nostros.apply(d);
        Counterparty cp = refdata.counterparty(d.counterpartyCode());
        String ref = MtMessage.mt300Ref(dealNo);
        mtMessages.insert(MtMessage.mt300(dealNo, mt300.build(d, params.ownBic(), cp.bic())));
        if (d.contractNo() != null) contracts.consume(d.contractNo(), dealNo, d.usdEquivalent());

        d.approve(approver, Instant.now());
        deals.save(d);
        String c = comment == null || comment.isBlank() ? null : comment.trim();
        audits.append(DealAudit.of(dealNo, approver, DealAudit.APPROVE, c));
        events.booked(d, journal.size(), ref);
        return new BookingResult(dealNo, journal.size(), ref);
    }
}
