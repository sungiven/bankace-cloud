package com.bankace.compliance.domain.rule;

import java.util.List;

public enum RuleCode {
    LARGE("R-LARGE", List.of("threshold")),
    STRUCT("R-STRUCT", List.of("lower", "upper", "windowDays", "minCount")),
    FREQ("R-FREQ", List.of("minCount")),
    ROUND("R-ROUND", List.of("multiple"));

    private final String dbCode;
    private final List<String> paramKeys;

    RuleCode(String dbCode, List<String> paramKeys) {
        this.dbCode = dbCode;
        this.paramKeys = paramKeys;
    }

    public String dbCode() { return dbCode; }

    List<String> paramKeys() { return paramKeys; }

    public static RuleCode fromDbCode(String dbCode) {
        for (RuleCode c : values()) {
            if (c.dbCode.equals(dbCode)) return c;
        }
        throw new IllegalArgumentException("未知规则编码: " + dbCode);
    }
}
