package com.bankace.compliance.infra.api;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.CurrentUsers;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.compliance.infra.ComplianceErrorCode;
import com.bankace.compliance.infra.rule.MonitoringRuleChangeEntity;
import com.bankace.compliance.infra.rule.MonitoringRuleChangeRepository;
import com.bankace.compliance.infra.rule.MonitoringRuleEntity;
import com.bankace.compliance.infra.rule.MonitoringRuleRepository;
import com.bankace.compliance.infra.rule.RuleCode;
import com.bankace.compliance.infra.rule.RuleParamsValidator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RuleController {
    private final MonitoringRuleRepository rules;
    private final MonitoringRuleChangeRepository ruleChanges;

    public RuleController(MonitoringRuleRepository rules, MonitoringRuleChangeRepository changes) {
        this.rules = rules;
        this.ruleChanges = changes;
    }

    public record RuleView(String code, String name, String category, String action, String severity,
                           boolean enabled, Map<String, Object> params, String updatedBy, Instant updatedAt,
                           long version) {
        static RuleView of(MonitoringRuleEntity r) {
            return new RuleView(r.getCode(), r.getName(), r.getCategory(), r.getAction(), r.getSeverity(),
                    r.isEnabled(), r.getParams(), r.getUpdatedBy(), r.getUpdatedAt(), r.getVersion());
        }
    }

    public record RuleChangeView(long id, String ruleCode, boolean oldEnabled, Map<String, Object> oldParams,
                                 boolean newEnabled, Map<String, Object> newParams, String actorId,
                                 String actorName, Instant at) {
        static RuleChangeView of(MonitoringRuleChangeEntity c) {
            return new RuleChangeView(c.getId(), c.getRuleCode(), c.isOldEnabled(), c.getOldParams(),
                    c.isNewEnabled(), c.getNewParams(), c.getActorId(), c.getActorName(), c.getAt());
        }
    }

    /**
     * version 可选：给出时须等于当前版本（取自 GET /rules），否则 409 CMP-4092（防止覆盖他人修改）；
     * 不给则以读到的当前版本为准（读改写之间的并发修改仍由 @Version 乐观锁兜底 → 409）。
     */
    public record UpdateRuleRequest(@NotNull Boolean enabled, @NotNull Map<String, Object> params, Long version) {}

    @GetMapping("/rules")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.VIEW)
    @Transactional(readOnly = true)
    public List<RuleView> list() {
        return rules.findAll(Sort.by("code")).stream().map(RuleView::of).toList();
    }

    @PutMapping("/rules/{code}")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.APPROVE)
    @Transactional
    public RuleView update(@PathVariable String code, @Valid @RequestBody UpdateRuleRequest req) {
        MonitoringRuleEntity r = rules.findById(code).orElseThrow(() ->
                new BusinessException(ComplianceErrorCode.RULE_NOT_FOUND, "规则不存在: " + code));
        if (req.version() != null && req.version() != r.getVersion()) {
            throw new BusinessException(ComplianceErrorCode.RULE_VERSION_CONFLICT,
                    "规则已被他人修改（当前版本 " + r.getVersion() + "，提交版本 " + req.version() + "），请刷新后重试");
        }
        RuleParamsValidator.validate(RuleCode.fromDbCode(code), req.params());
        CurrentUser user = CurrentUsers.current();
        Instant now = Instant.now();
        boolean oldEnabled = r.isEnabled();
        Map<String, Object> oldParams = new HashMap<>(r.getParams());
        Map<String, Object> newParams = new HashMap<>(req.params());
        r.setEnabled(req.enabled());
        r.setParams(newParams);
        r.setUpdatedBy(user.displayName());
        r.setUpdatedAt(now);
        MonitoringRuleEntity saved = rules.saveAndFlush(r);
        // 同一事务写变更历史：规则更新失败（含乐观锁冲突）则历史一并回滚
        ruleChanges.save(new MonitoringRuleChangeEntity(code, oldEnabled, oldParams, req.enabled(),
                new HashMap<>(newParams), user.userId(), user.displayName(), now));
        return RuleView.of(saved);
    }

    @GetMapping("/rules/{code}/changes")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.VIEW)
    @Transactional(readOnly = true)
    public List<RuleChangeView> changes(@PathVariable String code) {
        if (!rules.existsById(code)) {
            throw new BusinessException(ComplianceErrorCode.RULE_NOT_FOUND, "规则不存在: " + code);
        }
        return ruleChanges.findByRuleCodeOrderByAtDescIdDesc(code).stream().map(RuleChangeView::of).toList();
    }
}
