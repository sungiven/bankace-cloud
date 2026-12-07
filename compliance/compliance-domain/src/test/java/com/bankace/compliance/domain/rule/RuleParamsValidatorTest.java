package com.bankace.compliance.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleParamsValidatorTest {
    private Map<String, Object> struct() {
        return new HashMap<>(Map.of("lower", 950000, "upper", 1000000, "windowDays", 7, "minCount", 3));
    }

    private void assertRejected(RuleCode code, Map<String, Object> p) {
        assertThatThrownBy(() -> RuleParamsValidator.validate(code, p))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo("CMP-4001"));
    }

    @Test void validParamsAccepted() {
        assertThatCode(() -> RuleParamsValidator.validate(RuleCode.STRUCT, struct())).doesNotThrowAnyException();
        assertThatCode(() -> RuleParamsValidator.validate(RuleCode.LARGE, Map.of("threshold", "1000000.50")))
                .doesNotThrowAnyException();
    }

    @Test void missingKeyRejected() {
        Map<String, Object> p = struct();
        p.remove("minCount");
        assertRejected(RuleCode.STRUCT, p);
    }

    @Test void extraKeyRejected() {
        assertRejected(RuleCode.LARGE, Map.of("threshold", 1000000, "foo", 1));
    }

    @Test void negativeThresholdRejected() {
        assertRejected(RuleCode.LARGE, Map.of("threshold", -1));
    }

    @Test void structLowerNotBelowUpperRejected() {
        Map<String, Object> p = struct();
        p.put("lower", 1000000);
        assertRejected(RuleCode.STRUCT, p);
    }

    @Test void fractionalMinCountRejected() {
        assertRejected(RuleCode.FREQ, Map.of("minCount", 2.5));
    }

    // ---- 裁决 Z：取值范围 ----

    @Test void windowDaysBounds() {
        for (int ok : new int[] {1, 366}) {
            Map<String, Object> p = struct();
            p.put("windowDays", ok);
            assertThatCode(() -> RuleParamsValidator.validate(RuleCode.STRUCT, p)).doesNotThrowAnyException();
        }
        for (int bad : new int[] {0, 367}) {
            Map<String, Object> p = struct();
            p.put("windowDays", bad);
            assertRejected(RuleCode.STRUCT, p);
        }
    }

    @Test void minCountBounds() {
        assertThatCode(() -> RuleParamsValidator.validate(RuleCode.FREQ, Map.of("minCount", 1)))
                .doesNotThrowAnyException();
        assertThatCode(() -> RuleParamsValidator.validate(RuleCode.FREQ, Map.of("minCount", 10000)))
                .doesNotThrowAnyException();
        assertRejected(RuleCode.FREQ, Map.of("minCount", 0));
        assertRejected(RuleCode.FREQ, Map.of("minCount", 10001));
        Map<String, Object> p = struct();
        p.put("minCount", 10001);
        assertRejected(RuleCode.STRUCT, p);
    }

    @Test void thresholdUpperBound() {
        assertThatCode(() -> RuleParamsValidator.validate(RuleCode.LARGE, Map.of("threshold", 1_000_000_000_000L)))
                .doesNotThrowAnyException();
        assertRejected(RuleCode.LARGE, Map.of("threshold", "1000000000000.01"));
    }

    @Test void multipleUpperBound() {
        assertThatCode(() -> RuleParamsValidator.validate(RuleCode.ROUND, Map.of("multiple", "1000000000000")))
                .doesNotThrowAnyException();
        assertRejected(RuleCode.ROUND, Map.of("multiple", 1_000_000_000_001L));
    }

    @Test void structAmountUpperBounds() {
        Map<String, Object> ok = struct();
        ok.put("lower", 999_999_999_999L);
        ok.put("upper", 1_000_000_000_000L);
        assertThatCode(() -> RuleParamsValidator.validate(RuleCode.STRUCT, ok)).doesNotThrowAnyException();
        Map<String, Object> upper = struct();
        upper.put("upper", 1_000_000_000_001L);
        assertRejected(RuleCode.STRUCT, upper);
        Map<String, Object> lower = struct();
        lower.put("lower", 1_000_000_000_001L);
        lower.put("upper", 1_000_000_000_002L);
        assertRejected(RuleCode.STRUCT, lower);
    }
}
