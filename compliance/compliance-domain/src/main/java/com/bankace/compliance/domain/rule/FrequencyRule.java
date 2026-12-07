package com.bankace.compliance.domain.rule;

import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** R-FREQ：同主体同 tradeDate 笔数 ≥ minCount，当前笔触发；involved = 当日全部流水。 */
public class FrequencyRule implements MonitoringRule {
    @Override public RuleCode code() { return RuleCode.FREQ; }

    @Override
    public Optional<RuleResult> evaluate(RuleContext ctx, Map<String, Object> params) {
        int minCount = RuleParamsValidator.integer(params, "minCount");
        TxnFacts t = ctx.current();
        // 触发窗口 = 同一 tradeDate：involved 为当日该主体全部流水（含当前笔）
        List<TxnFacts> sameDay = ctx.subjectTxnsBetween(t.tradeDate(), t.tradeDate());
        int count = sameDay.size();
        if (count < minCount) return Optional.empty();
        return Optional.of(new RuleResult(code(), sameDay,
                Map.of("minCount", minCount, "count", count, "tradeDate", t.tradeDate().toString())));
    }
}
