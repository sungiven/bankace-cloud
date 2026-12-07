package com.bankace.treasury.infra.booking;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.CurrentUser;
import com.bankace.treasury.infra.TreasuryProperties;
import com.bankace.treasury.infra.accounting.AccountingService;
import com.bankace.treasury.infra.accounting.JournalEntryEntity;
import com.bankace.treasury.infra.clearing.Mt300Builder;
import com.bankace.treasury.infra.clearing.MtMessageEntity;
import com.bankace.treasury.infra.clearing.MtMessageRepository;
import com.bankace.treasury.infra.clearing.NostroService;
import com.bankace.treasury.infra.clearing.PositionService;
import com.bankace.treasury.application.check.PreTradeChecker;
import com.bankace.treasury.application.contracts.ContractService;
import com.bankace.treasury.application.limits.LimitService;
import com.bankace.treasury.application.refdata.CounterpartyBalanceService;
import com.bankace.treasury.application.refdata.ReferenceDataService;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.limits.LimitKey;
import com.bankace.treasury.domain.pricing.PricingResult;
import com.bankace.treasury.domain.quote.QuoteTerms;
import com.bankace.treasury.domain.refdata.Counterparty;
import com.bankace.treasury.domain.refdata.FxSettlement;
import com.bankace.treasury.infra.trading.DealAuditEntity;
import com.bankace.treasury.infra.trading.DealAuditRepository;
import com.bankace.treasury.infra.trading.DealEntity;
import com.bankace.treasury.infra.trading.DealRepository;
import com.bankace.treasury.infra.trading.DealStatus;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.infra.trading.event.DealEventPublisher;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 复核批准与成交联动（spec §5.3 / §5.6.4）：一个本地事务内完成 限额 → 分录 → 头寸 → 对手余额 → Nostro → MT300
 * → 合同回填 → 成交 ACTIVE + 审计 → Outbox(DealBooked)。任一步抛异常（含 BusinessException，属 RuntimeException，
 * 默认回滚规则即回滚）则整体回滚，成交保持 PENDING_REVIEW。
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
    private final DealEventPublisher events;
    private final TreasuryProperties props;

    public DealBookingService(DealRepository deals, DealAuditRepository audits, PreTradeChecker checker,
            LimitService limits, AccountingService accounting, PositionService positions,
            CounterpartyBalanceService balances, NostroService nostros, Mt300Builder mt300,
            MtMessageRepository mtMessages, ContractService contracts, ReferenceDataService refdata,
            DealEventPublisher events, TreasuryProperties props) {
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
        this.props = props;
    }

    @Transactional
    public BookingResult approve(String dealNo, String comment, CurrentUser user) {
        DealEntity d = deals.findForUpdate(dealNo).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.DEAL_NOT_FOUND, "成交不存在: " + dealNo));
        if (d.getStatus() != DealStatus.PENDING_REVIEW) {
            throw new BusinessException(TreasuryErrorCode.DEAL_NOT_PENDING, "成交状态不是待复核: " + d.getStatus());
        }
        if (d.getMakerId().equals(user.userId())) {
            throw new BusinessException(TreasuryErrorCode.MAKER_CHECKER_VIOLATION, "经办人不得复核自己的成交");
        }

        // 1) 按全局顺序取齐行锁
        List<LimitKey> keys = LimitKey.spotKeys(d.getCounterpartyCode());
        limits.lock(keys);
        FxSettlement settlement = settlement(d);
        balances.lock(settlement);
        nostros.lock(d);
        positions.lock(d);
        if (d.getContractNo() != null) contracts.lock(d.getContractNo());

        // 2) 锁下复检硬拦截（不含报价时效）
        List<CheckResult> blocks = checker.checkForApproval(terms(d), pricing(d));
        if (!blocks.isEmpty()) {
            throw new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "批准复检未通过", blocks);
        }

        // 3) 级联
        limits.consume(dealNo, keys, d.getUsdEquivalent());
        List<JournalEntryEntity> journal = accounting.postFxSpot(d);
        positions.apply(d);
        balances.apply(settlement);
        nostros.apply(d);
        Counterparty cp = refdata.counterparty(d.getCounterpartyCode());
        String ref = "MT300-" + dealNo;
        mtMessages.save(new MtMessageEntity(ref, dealNo, "MT300", "PENDING_SEND",
                mt300.build(d, props.getOwnBic(), cp.bic())));
        if (d.getContractNo() != null) contracts.consume(d.getContractNo(), dealNo, d.getUsdEquivalent());

        d.setStatus(DealStatus.ACTIVE);
        d.setCheckerId(user.userId());
        d.setCheckerName(user.name());
        d.setApprovedAt(Instant.now());
        deals.save(d);
        String c = comment == null || comment.isBlank() ? null : comment.trim();
        audits.save(new DealAuditEntity(dealNo, user.userId(), user.name(),
                user.primaryRole() == null ? "UNKNOWN" : user.primaryRole(), "APPROVE", c));
        events.booked(d, journal.size(), ref);
        return new BookingResult(dealNo, journal.size(), ref);
    }

    /** 以成交落库字段重建报价要素（批准复检用）。 */
    private static QuoteTerms terms(DealEntity d) {
        return new QuoteTerms(d.getPair(), d.getSide(), d.getNotional(), d.getSpreadMethod(), d.getSpreadValue(),
                d.getCounterpartyCode(), d.getValueDate(), d.getContractNo());
    }

    /** 以成交落库字段重建定价结果（批准复检用）。 */
    private static PricingResult pricing(DealEntity d) {
        return new PricingResult(d.getMid(), d.getBid(), d.getOffer(), d.getEffectiveSpread(), d.getClientRate(),
                d.getCounterAmount(), d.getSpreadIncome(), d.getDeviationPct(), d.getUsdEquivalent());
    }

    private static FxSettlement settlement(DealEntity d) {
        return new FxSettlement(d.getCounterpartyCode(), d.getSide(), d.getBaseCcy(), d.getTermCcy(), d.getNotional(),
                d.getCounterAmount());
    }
}
