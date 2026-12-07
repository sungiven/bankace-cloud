package com.bankace.compliance.application.monitoring;

import com.bankace.common.error.BusinessException;
import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.InvalidEventException;
import com.bankace.common.idempotency.IdempotentHandler;
import com.bankace.compliance.application.IngestDealUseCase;
import com.bankace.compliance.application.alert.AlertService;
import com.bankace.compliance.application.port.MonitoredTxnRepository;
import com.bankace.compliance.application.port.RuleDefinitionRepository;
import com.bankace.compliance.application.port.SubjectLock;
import com.bankace.compliance.domain.ComplianceErrorCode;
import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import com.bankace.compliance.domain.monitoring.TxnFacts;
import com.bankace.compliance.domain.rule.MonitoringRule;
import com.bankace.compliance.domain.rule.RuleCode;
import com.bankace.compliance.domain.rule.RuleContext;
import com.bankace.compliance.domain.rule.RuleDefinition;
import com.bankace.compliance.domain.rule.RuleParamsValidator;
import com.bankace.compliance.domain.rule.RuleResult;
import com.bankace.contracts.treasury.DealBooked;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DealBooked → 监控流水 → 规则评估 → 命中记录 / 告警。整笔处理在一个本地事务内：
 * processed_event 去重 → 主体锁（同一主体串行，聚合规则不漏数）→ 写流水 → 逐条规则评估。
 */
@Service
public class MonitoringService implements IngestDealUseCase {
    /** 消费者名：幂等去重键与 Kafka 消费组共用。 */
    public static final String CONSUMER = "compliance-monitor";
    /** tradeDate 缺失（旧事件）时，approvedAt 按此时区换算成交日。 */
    static final ZoneId TRADE_ZONE = ZoneId.of("Asia/Almaty");
    private static final Logger log = LoggerFactory.getLogger(MonitoringService.class);

    private final IdempotentHandler idempotent;
    private final SubjectLock subjectLock;
    private final MonitoredTxnRepository txns;
    private final RuleDefinitionRepository ruleConfigs;
    private final Map<RuleCode, MonitoringRule> rules = new EnumMap<>(RuleCode.class);
    private final AlertService alertService;

    public MonitoringService(IdempotentHandler idempotent, SubjectLock subjectLock, MonitoredTxnRepository txns,
                             RuleDefinitionRepository ruleConfigs, List<MonitoringRule> rules,
                             AlertService alertService) {
        this.idempotent = idempotent;
        this.subjectLock = subjectLock;
        this.txns = txns;
        this.ruleConfigs = ruleConfigs;
        this.alertService = alertService;
        for (MonitoringRule r : rules) {
            if (this.rules.put(r.code(), r) != null) {
                throw new IllegalStateException("duplicate MonitoringRule for " + r.code());
            }
        }
    }

    @Override
    @Transactional
    public void ingest(EventEnvelope<DealBooked> env) {
        DealBooked d = env.payload();
        // 校验在任何写库之前：非法载荷 → InvalidEventException（不重试，进死信）
        LocalDate tradeDate = validate(env, d);
        idempotent.handleOnce(CONSUMER, env.eventId(), () -> process(env, d, tradeDate));
    }

    static LocalDate validate(EventEnvelope<DealBooked> env, DealBooked d) {
        String where = " (eventId=" + env.eventId() + ")";
        if (d == null) throw new InvalidEventException("DealBooked payload missing" + where);
        if (isBlank(d.dealNo())) throw new InvalidEventException("DealBooked.dealNo missing" + where);
        where = " (eventId=" + env.eventId() + ", dealNo=" + d.dealNo() + ")";
        if (isBlank(d.counterpartyCode())) {
            throw new InvalidEventException("DealBooked.counterpartyCode missing" + where);
        }
        if (d.usdEquivalent() == null || d.usdEquivalent().signum() <= 0) {
            throw new InvalidEventException("DealBooked.usdEquivalent missing or not positive" + where);
        }
        if (d.notional() == null || d.notional().signum() <= 0) {
            throw new InvalidEventException("DealBooked.notional missing or not positive" + where);
        }
        if (d.tradeDate() != null) return d.tradeDate();
        if (d.approvedAt() == null) {
            throw new InvalidEventException("DealBooked has neither tradeDate nor approvedAt" + where);
        }
        return d.approvedAt().atZone(TRADE_ZONE).toLocalDate();
    }

    private void process(EventEnvelope<DealBooked> env, DealBooked d, LocalDate tradeDate) {
        String subject = d.counterpartyCode();
        // 同一主体串行：事务级锁，提交/回滚时自动释放
        subjectLock.lock(subject);

        if (txns.existsBySourceRef(d.dealNo())) {
            // 同一成交以不同 eventId 重发：业务键已登记，不重复计数
            log.warn("deal {} already monitored, event {} ignored", d.dealNo(), env.eventId());
            return;
        }
        MonitoredTxn txn = txns.insert(new MonitoredTxn(null, d.dealNo(), MonitoredTxn.SOURCE_FX_DEAL, subject,
                tradeDate, d.product(), d.side() == null ? null : d.side().name(), d.pair(), d.notional(),
                baseCcy(d.pair()), d.usdEquivalent(), d.valueDate(), env.eventId().toString(), Instant.now()));
        TxnFacts current = txn.toFacts();
        RuleContext ctx = new RepositoryRuleContext(current);

        List<RuleDefinition> enabled = ruleConfigs.findAll().stream()
                .filter(RuleDefinition::enabled)
                .sorted(Comparator.comparing(RuleDefinition::code))
                .toList();
        for (RuleDefinition cfg : enabled) {
            evaluate(cfg, ctx).ifPresent(result -> alertService.onHit(cfg, current, result));
        }
    }

    /** 单条规则评估；配置损坏（未知编码 / 参数非法）只跳过该规则并记 ERROR，不影响其它规则与本事件。 */
    private Optional<RuleResult> evaluate(RuleDefinition cfg, RuleContext ctx) {
        RuleCode code;
        try {
            code = RuleCode.fromDbCode(cfg.code());
        } catch (IllegalArgumentException e) {
            log.error("rule {} skipped: no implementation for this code", cfg.code());
            return Optional.empty();
        }
        MonitoringRule rule = rules.get(code);
        if (rule == null) {
            log.error("rule {} skipped: no MonitoringRule bean", cfg.code());
            return Optional.empty();
        }
        try {
            RuleParamsValidator.validate(code, cfg.params());
            return rule.evaluate(ctx, cfg.params());
        } catch (BusinessException e) {
            if (e.getCode() != ComplianceErrorCode.INVALID_RULE_PARAMS) throw e;
            log.error("rule {} skipped: invalid params {} ({})", cfg.code(), cfg.params(), e.getMessage());
            return Optional.empty();
        }
    }

    private static String baseCcy(String pair) {
        if (pair == null) return null;
        int slash = pair.indexOf('/');
        return slash > 0 ? pair.substring(0, slash) : null;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /** 规则数据访问：同事务内查询，已写入的当前笔可见。 */
    private final class RepositoryRuleContext implements RuleContext {
        private final TxnFacts current;

        RepositoryRuleContext(TxnFacts current) {
            this.current = current;
        }

        @Override
        public TxnFacts current() {
            return current;
        }

        @Override
        public List<TxnFacts> subjectTxnsBetween(LocalDate from, LocalDate to) {
            return txns.findFacts(current.subjectCode(), from, to);
        }
    }
}
