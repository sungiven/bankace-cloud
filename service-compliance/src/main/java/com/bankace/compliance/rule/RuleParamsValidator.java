package com.bankace.compliance.rule;

import com.bankace.common.error.BusinessException;
import com.bankace.compliance.ComplianceErrorCode;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 规则参数校验与取值（JSONB 反序列化后数值可能是 Integer/Long/BigDecimal/String，统一经 BigDecimal 规范化）。 */
public final class RuleParamsValidator {
    private RuleParamsValidator() {}

    public static void validate(RuleCode code, Map<String, Object> params) {
        if (params == null) throw invalid("参数不能为空");
        Set<String> expected = new HashSet<>(code.paramKeys());
        if (!params.keySet().equals(expected)) {
            throw invalid("参数键必须为 " + code.paramKeys() + "，实际 " + params.keySet());
        }
        switch (code) {
            case LARGE -> decimal(params, "threshold");
            case STRUCT -> {
                BigDecimal lower = decimal(params, "lower");
                BigDecimal upper = decimal(params, "upper");
                if (lower.compareTo(upper) >= 0) throw invalid("lower 必须小于 upper");
                integer(params, "windowDays");
                integer(params, "minCount");
            }
            case FREQ -> integer(params, "minCount");
            case ROUND -> decimal(params, "multiple");
        }
    }

    /** 取正数金额。 */
    static BigDecimal decimal(Map<String, Object> params, String key) {
        BigDecimal v = parse(params, key);
        if (v.signum() <= 0) throw invalid(key + " 必须为正数");
        return v;
    }

    /** 取正整数。 */
    static int integer(Map<String, Object> params, String key) {
        BigDecimal v = parse(params, key);
        int i;
        try {
            i = v.intValueExact();
        } catch (ArithmeticException e) {
            throw invalid(key + " 必须为正整数");
        }
        if (i <= 0) throw invalid(key + " 必须为正整数");
        return i;
    }

    private static BigDecimal parse(Map<String, Object> params, String key) {
        Object v = params.get(key);
        if (v == null) throw invalid("缺少参数 " + key);
        try {
            return new BigDecimal(String.valueOf(v));
        } catch (NumberFormatException e) {
            throw invalid(key + " 不是合法数字");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ComplianceErrorCode.INVALID_RULE_PARAMS, message);
    }
}
