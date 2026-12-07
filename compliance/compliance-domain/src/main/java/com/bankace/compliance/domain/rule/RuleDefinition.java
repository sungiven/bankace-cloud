package com.bankace.compliance.domain.rule;

import com.bankace.common.error.BusinessException;
import com.bankace.compliance.domain.ComplianceErrorCode;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * 监控规则定义（库中一行规则配置）：编码、启停、参数、版本与最后修改人。
 * action / severity 按库中原值保存（字符串），仅 {@link RuleAction#RECORD_ONLY} 不生成告警。
 */
public final class RuleDefinition {
    private final String code;
    private final String name;
    private final String category;
    private final String action;
    private final String severity;
    private boolean enabled;
    private Map<String, Object> params;
    private String updatedBy;
    private Instant updatedAt;
    private final long version;

    public RuleDefinition(String code, String name, String category, String action, String severity, boolean enabled,
                          Map<String, Object> params, String updatedBy, Instant updatedAt, long version) {
        this.code = code;
        this.name = name;
        this.category = category;
        this.action = action;
        this.severity = severity;
        this.enabled = enabled;
        this.params = params;
        this.updatedBy = updatedBy;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** 仅记录命中、不生成告警。 */
    public boolean recordOnly() {
        return RuleAction.RECORD_ONLY.name().equals(action);
    }

    /**
     * 修改启停与参数，返回变更记录。
     *
     * @param expectedVersion 可空；给出时须等于当前版本，否则 CMP-4092
     * @throws BusinessException CMP-4092 版本不符；CMP-4001 参数非法
     */
    public RuleChange update(boolean newEnabled, Map<String, Object> newParams, Long expectedVersion,
                             String actorId, String actorName, Instant now) {
        if (expectedVersion != null && expectedVersion != version) {
            throw new BusinessException(ComplianceErrorCode.RULE_VERSION_CONFLICT,
                    "规则已被他人修改（当前版本 " + version + "，提交版本 " + expectedVersion + "），请刷新后重试");
        }
        RuleParamsValidator.validate(RuleCode.fromDbCode(code), newParams);
        boolean oldEnabled = enabled;
        Map<String, Object> oldParams = new HashMap<>(params);
        Map<String, Object> applied = new HashMap<>(newParams);
        this.enabled = newEnabled;
        this.params = applied;
        this.updatedBy = actorName;
        this.updatedAt = now;
        return new RuleChange(null, code, oldEnabled, oldParams, newEnabled, new HashMap<>(applied), actorId,
                actorName, now);
    }

    public String code() { return code; }
    public String name() { return name; }
    public String category() { return category; }
    public String action() { return action; }
    public String severity() { return severity; }
    public boolean enabled() { return enabled; }
    public Map<String, Object> params() { return params; }
    public String updatedBy() { return updatedBy; }
    public Instant updatedAt() { return updatedAt; }
    public long version() { return version; }
}
