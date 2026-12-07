package com.bankace.compliance.domain.rule;

import static com.bankace.compliance.domain.rule.RuleTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FrequencyRuleTest {
    private final FrequencyRule rule = new FrequencyRule();
    private final Map<String, Object> params = Map.of("minCount", 20);

    private Optional<RuleResult> evalSameDay(int count, int otherDays) {
        List<TxnFacts> all = new ArrayList<>();
        for (int i = 0; i < count; i++) all.add(txn(day(3), "1000"));
        for (int i = 0; i < otherDays; i++) all.add(txn(day(4), "1000"));
        TxnFacts current = all.get(count - 1);
        return rule.evaluate(ctx(current, all), params);
    }

    @Test void twentiethTxnSameDayHits() {
        RuleResult r = evalSameDay(20, 0).orElseThrow();
        assertThat(r.code()).isEqualTo(RuleCode.FREQ);
        assertThat(r.involved()).hasSize(20);
    }

    @Test void involvedIsAllSameDayTxnsOnly() {
        RuleResult r = evalSameDay(21, 5).orElseThrow();
        assertThat(r.involved()).hasSize(21).allMatch(t -> t.tradeDate().equals(day(3)));
    }

    @Test void nineteenMisses() { assertThat(evalSameDay(19, 0)).isEmpty(); }

    @Test void otherDaysNotCounted() { assertThat(evalSameDay(19, 5)).isEmpty(); }
}
