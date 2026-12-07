package com.bankace.compliance.domain.rule;

import static com.bankace.compliance.domain.rule.RuleTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RoundAmountRuleTest {
    private final RoundAmountRule rule = new RoundAmountRule();
    private final Map<String, Object> params = Map.of("multiple", 100000);

    private Optional<RuleResult> eval(String notional) {
        TxnFacts t = txn(D1, "1000", notional);
        return rule.evaluate(ctx(t, List.of(t)), params);
    }

    @Test void multipleHits() {
        RuleResult r = eval("1000000").orElseThrow();
        assertThat(r.code()).isEqualTo(RuleCode.ROUND);
        assertThat(r.involved()).hasSize(1);
    }

    @Test void nonMultipleMisses() { assertThat(eval("1050001")).isEmpty(); }

    @Test void case1NotionalHits() { assertThat(eval("1000000.00")).isPresent(); }
}
