package com.bankace.compliance.infra.rule;

import com.bankace.compliance.infra.monitoring.TxnFacts;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** R-LARGE：单笔 usdAmount ≥ threshold。 */
@Component
public class LargeAmountRule implements MonitoringRule {
    @Override public RuleCode code() { return RuleCode.LARGE; }

    @Override
    public Optional<RuleResult> evaluate(RuleContext ctx, Map<String, Object> params) {
        BigDecimal threshold = RuleParamsValidator.decimal(params, "threshold");
        TxnFacts t = ctx.current();
        if (t.usdAmount().compareTo(threshold) < 0) return Optional.empty();
        return Optional.of(new RuleResult(code(), List.of(t),
                Map.of("threshold", threshold, "usdAmount", t.usdAmount())));
    }
}
