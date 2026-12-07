package com.bankace.compliance.domain.rule;

import static com.bankace.compliance.domain.rule.RuleTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LargeAmountRuleTest {
    private final LargeAmountRule rule = new LargeAmountRule();
    private final Map<String, Object> params = Map.of("threshold", 1000000);

    private Optional<RuleResult> eval(String usd) {
        TxnFacts t = txn(D1, usd);
        return rule.evaluate(ctx(t, List.of(t)), params);
    }

    @Test void exactlyThresholdHits() {
        RuleResult r = eval("1000000.00").orElseThrow();
        assertThat(r.code()).isEqualTo(RuleCode.LARGE);
        assertThat(r.involved()).hasSize(1);
        assertThat(r.details()).containsKey("threshold");
    }

    @Test void justBelowMisses() { assertThat(eval("999999.99")).isEmpty(); }

    @Test void case1Hits() { assertThat(eval("1085000.00")).isPresent(); }
}
