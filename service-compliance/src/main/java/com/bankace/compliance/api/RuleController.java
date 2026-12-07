package com.bankace.compliance.api;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.CurrentUsers;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.compliance.ComplianceErrorCode;
import com.bankace.compliance.rule.MonitoringRuleEntity;
import com.bankace.compliance.rule.MonitoringRuleRepository;
import com.bankace.compliance.rule.RuleCode;
import com.bankace.compliance.rule.RuleParamsValidator;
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

    public RuleController(MonitoringRuleRepository rules) {
        this.rules = rules;
    }

    public record RuleView(String code, String name, String category, String action, String severity,
                           boolean enabled, Map<String, Object> params, String updatedBy, Instant updatedAt) {
        static RuleView of(MonitoringRuleEntity r) {
            return new RuleView(r.getCode(), r.getName(), r.getCategory(), r.getAction(), r.getSeverity(),
                    r.isEnabled(), r.getParams(), r.getUpdatedBy(), r.getUpdatedAt());
        }
    }

    public record UpdateRuleRequest(@NotNull Boolean enabled, @NotNull Map<String, Object> params) {}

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
        RuleParamsValidator.validate(RuleCode.fromDbCode(code), req.params());
        CurrentUser user = CurrentUsers.current();
        r.setEnabled(req.enabled());
        r.setParams(new HashMap<>(req.params()));
        r.setUpdatedBy(user.username() != null ? user.username() : user.userId());
        r.setUpdatedAt(Instant.now());
        return RuleView.of(rules.saveAndFlush(r));
    }
}
