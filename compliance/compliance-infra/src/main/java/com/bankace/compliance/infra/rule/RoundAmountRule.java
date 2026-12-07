package com.bankace.compliance.infra.rule;

import com.bankace.compliance.infra.monitoring.TxnFacts;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** R-ROUND：名义本金是 multiple 的整数倍（仅记录，不生成告警）。 */
@Component
public class RoundAmountRule implements MonitoringRule {
    @Override public RuleCode code() { return RuleCode.ROUND; }

    @Override
    public Optional<RuleResult> evaluate(RuleContext ctx, Map<String, Object> params) {
        BigDecimal multiple = RuleParamsValidator.decimal(params, "multiple");
        TxnFacts t = ctx.current();
        if (t.notional().remainder(multiple).signum() != 0) return Optional.empty();
        return Optional.of(new RuleResult(code(), List.of(t),
                Map.of("multiple", multiple, "notional", t.notional())));
    }
}
