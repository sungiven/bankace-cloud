package com.bankace.compliance.infra.alert;

import com.bankace.compliance.infra.monitoring.RuleHitRepository;
import com.bankace.compliance.infra.monitoring.TxnFacts;
import com.bankace.compliance.infra.rule.MonitoringRuleEntity;
import com.bankace.compliance.infra.rule.RuleAction;
import com.bankace.compliance.infra.rule.RuleCode;
import com.bankace.compliance.infra.rule.RuleResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * 规则命中 → 命中记录与告警（生成 / 归并）。须在 {@code MonitoringService} 的事务内、持有主体 advisory 锁时调用，
 * 因此同一主体的归并判断是串行的；告警行另加 FOR UPDATE，防与处置操作并发。
 */
@Service
public class AlertService {
    private static final Logger log = LoggerFactory.getLogger(AlertService.class);
    static final String SYSTEM_ACTOR = "system";
    static final String SYSTEM_ROLE = "SYSTEM";

    private final AlertRepository alerts;
    private final AlertTxnRepository alertTxns;
    private final AlertActionRepository actions;
    private final RuleHitRepository ruleHits;
    private final ObjectMapper json;

    public AlertService(AlertRepository alerts, AlertTxnRepository alertTxns, AlertActionRepository actions,
                        RuleHitRepository ruleHits, ObjectMapper json) {
        this.alerts = alerts;
        this.alertTxns = alertTxns;
        this.actions = actions;
        this.ruleHits = ruleHits;
        this.json = json;
    }

    /**
     * 处理一次规则命中。
     *
     * @param current 触发评估的当前流水（总是挂上告警；告警编号的年份取其 tradeDate）
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void onHit(MonitoringRuleEntity rule, TxnFacts current, RuleResult result) {
        List<TxnFacts> involved = withCurrent(result.involved(), current);
        String detailsJson = toJson(result.details());
        for (TxnFacts t : involved) {
            ruleHits.insertIgnore(t.id(), rule.getCode(), detailsJson);
        }
        if (RuleAction.RECORD_ONLY.name().equals(rule.getAction())) {
            return;
        }
        Instant now = Instant.now();
        if (RuleCode.fromDbCode(rule.getCode()) == RuleCode.LARGE) {
            // 每笔一条告警
            for (TxnFacts t : involved) {
                createAlert(rule, current, List.of(t), result, now);
            }
            return;
        }
        // R-STRUCT / R-FREQ：归并到同 (rule, subject) 的活动告警；跳过已挂在同规则同主体任一告警上的流水
        String subject = current.subjectCode();
        Set<Long> attached = new HashSet<>(alertTxns.findAttachedTxnIds(rule.getCode(), subject,
                involved.stream().map(TxnFacts::id).toList()));
        List<TxnFacts> fresh = involved.stream()
                .filter(t -> !attached.contains(t.id()) || t.id().equals(current.id()))
                .toList();
        List<AlertEntity> active = alerts.findForUpdate(rule.getCode(), subject, AlertStatus.ACTIVE);
        if (active.isEmpty()) {
            createAlert(rule, current, fresh, result, now);
            return;
        }
        if (active.size() > 1) {
            log.warn("more than one active alert for rule={} subject={} ({}); attaching to the oldest {}",
                    rule.getCode(), subject, active.size(), active.get(0).getAlertNo());
        }
        AlertEntity alert = active.get(0);
        for (TxnFacts t : fresh) {
            if (attached.contains(t.id())) {
                continue;  // 防御：当前笔已挂过（同一流水只评估一次，正常不会发生），避免违反 uq_alert_txn
            }
            attach(alert, t, now);
            actions.save(new AlertActionEntity(alert.getId(), AlertActionEntity.ATTACH_TXN, SYSTEM_ACTOR,
                    SYSTEM_ACTOR, SYSTEM_ROLE, "追加流水 " + t.sourceRef(), now));
        }
    }

    private void createAlert(MonitoringRuleEntity rule, TxnFacts current, List<TxnFacts> txns, RuleResult result,
                             Instant now) {
        String alertNo = "ALT-" + current.tradeDate().getYear() + "-" + alerts.nextAlertSeq();
        AlertEntity alert = alerts.save(new AlertEntity(alertNo, rule.getCode(), current.subjectCode(),
                rule.getSeverity(), now));
        for (TxnFacts t : txns) {
            attach(alert, t, now);
        }
        actions.save(new AlertActionEntity(alert.getId(), AlertActionEntity.CREATE, SYSTEM_ACTOR, SYSTEM_ACTOR,
                SYSTEM_ROLE, "规则 " + rule.getCode() + " 命中：" + result.details(), now));
        log.info("alert {} raised: rule={} subject={} txns={} usd={}", alertNo, rule.getCode(),
                current.subjectCode(), alert.getTxnCount(), alert.getTotalUsdAmount());
    }

    private void attach(AlertEntity alert, TxnFacts t, Instant now) {
        alertTxns.save(new AlertTxnEntity(alert.getId(), t.id()));
        alert.addTxn(t.usdAmount(), now);
    }

    private static List<TxnFacts> withCurrent(List<TxnFacts> involved, TxnFacts current) {
        Map<Long, TxnFacts> byId = new LinkedHashMap<>();
        for (TxnFacts t : involved) byId.put(t.id(), t);
        byId.putIfAbsent(current.id(), current);
        return new ArrayList<>(byId.values());
    }

    private String toJson(Map<String, Object> details) {
        try {
            return json.writeValueAsString(details);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialize rule hit details", e);
        }
    }
}
