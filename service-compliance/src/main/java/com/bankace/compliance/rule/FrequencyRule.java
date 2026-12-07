package com.bankace.compliance.rule;

import com.bankace.compliance.monitoring.TxnFacts;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** R-FREQ：同主体同 tradeDate 笔数 ≥ minCount，当前笔触发。 */
@Component
public class FrequencyRule implements MonitoringRule {
    @Override public RuleCode code() { return RuleCode.FREQ; }

    @Override
    public Optional<RuleResult> evaluate(RuleContext ctx, Map<String, Object> params) {
        int minCount = RuleParamsValidator.integer(params, "minCount");
        TxnFacts t = ctx.current();
        int count = ctx.subjectTxnsBetween(t.tradeDate(), t.tradeDate()).size();
        if (count < minCount) return Optional.empty();
        return Optional.of(new RuleResult(code(), List.of(t),
                Map.of("minCount", minCount, "count", count, "tradeDate", t.tradeDate().toString())));
    }
}
