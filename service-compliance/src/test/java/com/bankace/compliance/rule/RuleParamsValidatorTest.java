package com.bankace.compliance.rule;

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
}
