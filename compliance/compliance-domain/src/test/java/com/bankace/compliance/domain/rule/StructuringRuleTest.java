package com.bankace.compliance.domain.rule;

import static com.bankace.compliance.domain.rule.RuleTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StructuringRuleTest {
    private final StructuringRule rule = new StructuringRule();
    private final Map<String, Object> params =
            Map.of("lower", 950000, "upper", 1000000, "windowDays", 7, "minCount", 3);

    private Optional<RuleResult> eval(TxnFacts current, TxnFacts... stored) {
        return rule.evaluate(ctx(current, List.of(stored)), params);
    }

    @Test void threeInSevenDaysHit() {
        TxnFacts a = txn(day(1), "980000"), b = txn(day(4), "980000"), c = txn(day(7), "980000");
        RuleResult r = eval(c, a, b).orElseThrow();
        assertThat(r.code()).isEqualTo(RuleCode.STRUCT);
        assertThat(r.involved()).containsExactlyInAnyOrder(a, b, c);
    }

    @Test void spanOfEightDaysMisses() {
        TxnFacts a = txn(day(1), "980000"), b = txn(day(4), "980000"), c = txn(day(8), "980000");
        assertThat(eval(c, a, b)).isEmpty();
    }

    @Test void upperBoundExcluded() {
        TxnFacts a = txn(day(1), "980000"), b = txn(day(4), "980000"), c = txn(day(7), "1000000");
        assertThat(eval(c, a, b)).isEmpty();
    }

    @Test void lowerBoundIncluded() {
        TxnFacts a = txn(day(1), "980000"), b = txn(day(4), "980000"), c = txn(day(7), "950000");
        assertThat(eval(c, a, b)).isPresent();
    }

    @Test void structOutOfOrderTriggersOnLastArrival() {
        TxnFacts d10 = txn(day(10), "980000"), d8 = txn(day(8), "980000"), d9 = txn(day(9), "980000");
        RuleResult r = eval(d9, d10, d8).orElseThrow();
        assertThat(r.involved()).containsExactlyInAnyOrder(d10, d8, d9);
    }

    @Test void nonBorderlineCurrentIsNotEvaluated() {
        TxnFacts a = txn(day(5), "980000"), b = txn(day(6), "980000"), c = txn(day(7), "980000");
        TxnFacts cur = txn(day(6), "500000");
        assertThat(eval(cur, a, b, c)).isEmpty();
    }
}
