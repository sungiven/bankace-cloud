package com.bankace.compliance.application.alert;

import com.bankace.compliance.application.port.AlertActionRepository;
import com.bankace.compliance.application.port.AlertNumberGenerator;
import com.bankace.compliance.application.port.AlertRepository;
import com.bankace.compliance.application.port.AlertTxnRepository;
import com.bankace.compliance.application.port.RuleHitRepository;
import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertAction;
import com.bankace.compliance.domain.alert.AlertActionType;
import com.bankace.compliance.domain.monitoring.TxnFacts;
import com.bankace.compliance.domain.rule.RuleCode;
import com.bankace.compliance.domain.rule.RuleDefinition;
import com.bankace.compliance.domain.rule.RuleResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 规则命中 → 命中记录与告警（生成 / 归并）。须在 {@code MonitoringService} 的事务内、持有主体锁时调用，
 * 因此同一主体的归并判断是串行的；告警行另加 FOR UPDATE，防与处置操作并发。
 */
@Service
public class AlertService {
    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AlertRepository alerts;
    private final AlertTxnRepository alertTxns;
    private final AlertActionRepository actions;
    private final RuleHitRepository ruleHits;
    private final AlertNumberGenerator numbers;

    public AlertService(AlertRepository alerts, AlertTxnRepository alertTxns, AlertActionRepository actions,
                        RuleHitRepository ruleHits, AlertNumberGenerator numbers) {
        this.alerts = alerts;
        this.alertTxns = alertTxns;
        this.actions = actions;
        this.ruleHits = ruleHits;
        this.numbers = numbers;
    }

    /**
     * 处理一次规则命中。
     *
     * @param current 触发评估的当前流水（总是挂上告警；告警编号的年份取其 tradeDate）
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onHit(RuleDefinition rule, TxnFacts current, RuleResult result) {
        List<TxnFacts> involved = withCurrent(result.involved(), current);
        for (TxnFacts t : involved) {
            ruleHits.insertIgnore(t.id(), rule.code(), result.details());
        }
        if (rule.recordOnly()) {
            return;
        }
        Instant now = Instant.now();
        if (RuleCode.fromDbCode(rule.code()) == RuleCode.LARGE) {
            // 每笔一条告警
            for (TxnFacts t : involved) {
                createAlert(rule, current, List.of(t), result, now);
            }
            return;
        }
        // R-STRUCT / R-FREQ：归并到同 (rule, subject) 的活动告警；跳过已挂在同规则同主体任一告警上的流水
        String subject = current.subjectCode();
        Set<Long> attached = new HashSet<>(alertTxns.findAttachedTxnIds(rule.code(), subject,
                involved.stream().map(TxnFacts::id).toList()));
        List<TxnFacts> fresh = involved.stream()
                .filter(t -> !attached.contains(t.id()) || t.id().equals(current.id()))
                .toList();
        List<Alert> active = alerts.findActiveForUpdate(rule.code(), subject);
        if (active.isEmpty()) {
            createAlert(rule, current, fresh, result, now);
            return;
        }
        if (active.size() > 1) {
            log.warn("more than one active alert for rule={} subject={} ({}); attaching to the oldest {}",
                    rule.code(), subject, active.size(), active.get(0).alertNo());
        }
        Alert alert = active.get(0);
        for (TxnFacts t : fresh) {
            if (attached.contains(t.id())) {
                continue;  // 防御：当前笔已挂过（同一流水只评估一次，正常不会发生），避免违反 uq_alert_txn
            }
            attach(alert, t, now);
            actions.append(AlertAction.system(alert.id(), AlertActionType.ATTACH_TXN, "追加流水 " + t.sourceRef(),
                    now));
        }
        alerts.save(alert);
    }

    private void createAlert(RuleDefinition rule, TxnFacts current, List<TxnFacts> txns, RuleResult result,
                             Instant now) {
        String alertNo = Alert.number(current.tradeDate().getYear(), numbers.nextSequence());
        Alert alert = alerts.save(Alert.open(alertNo, rule.code(), current.subjectCode(), rule.severity(), now));
        for (TxnFacts t : txns) {
            attach(alert, t, now);
        }
        alerts.save(alert);
        actions.append(AlertAction.system(alert.id(), AlertActionType.CREATE,
                "规则 " + rule.code() + " 命中：" + result.details(), now));
        log.info("alert {} raised: rule={} subject={} txns={} usd={}", alertNo, rule.code(),
                current.subjectCode(), alert.txnCount(), alert.totalUsdAmount());
    }

    private void attach(Alert alert, TxnFacts t, Instant now) {
        alertTxns.attach(alert.id(), t.id());
        alert.addTxn(t.usdAmount(), now);
    }

    private static List<TxnFacts> withCurrent(List<TxnFacts> involved, TxnFacts current) {
        Map<Long, TxnFacts> byId = new LinkedHashMap<>();
        for (TxnFacts t : involved) byId.put(t.id(), t);
        byId.putIfAbsent(current.id(), current);
        return new ArrayList<>(byId.values());
    }
}
