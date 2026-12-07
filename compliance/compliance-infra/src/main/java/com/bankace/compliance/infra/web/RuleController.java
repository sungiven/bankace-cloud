package com.bankace.compliance.infra.web;

import com.bankace.common.security.CurrentUsers;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.compliance.application.rule.RuleService;
import com.bankace.compliance.domain.rule.RuleChange;
import com.bankace.compliance.domain.rule.RuleDefinition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RuleController {
    private final RuleService rules;

    public RuleController(RuleService rules) {
        this.rules = rules;
    }

    public record RuleView(String code, String name, String category, String action, String severity,
                           boolean enabled, Map<String, Object> params, String updatedBy, Instant updatedAt,
                           long version) {
        static RuleView of(RuleDefinition r) {
            return new RuleView(r.code(), r.name(), r.category(), r.action(), r.severity(), r.enabled(), r.params(),
                    r.updatedBy(), r.updatedAt(), r.version());
        }
    }

    public record RuleChangeView(long id, String ruleCode, boolean oldEnabled, Map<String, Object> oldParams,
                                 boolean newEnabled, Map<String, Object> newParams, String actorId,
                                 String actorName, Instant at) {
        static RuleChangeView of(RuleChange c) {
            return new RuleChangeView(c.id(), c.ruleCode(), c.oldEnabled(), c.oldParams(), c.newEnabled(),
                    c.newParams(), c.actorId(), c.actorName(), c.at());
        }
    }

    /**
     * version 可选：给出时须等于当前版本（取自 GET /rules），否则 409 CMP-4092（防止覆盖他人修改）；
     * 不给则以读到的当前版本为准（读改写之间的并发修改仍由 @Version 乐观锁兜底 → 409）。
     */
    public record UpdateRuleRequest(@NotNull Boolean enabled, @NotNull Map<String, Object> params, Long version) {}

    @GetMapping("/rules")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.VIEW)
    public List<RuleView> list() {
        return rules.list().stream().map(RuleView::of).toList();
    }

    @PutMapping("/rules/{code}")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.APPROVE)
    public RuleView update(@PathVariable String code, @Valid @RequestBody UpdateRuleRequest req) {
        return RuleView.of(rules.update(code, req.enabled(), req.params(), req.version(), CurrentUsers.current()));
    }

    @GetMapping("/rules/{code}/changes")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.VIEW)
    public List<RuleChangeView> changes(@PathVariable String code) {
        return rules.changes(code).stream().map(RuleChangeView::of).toList();
    }
}
