package com.bankace.compliance.infra.rule;

import com.bankace.compliance.infra.monitoring.TxnFacts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * R-STRUCT：当前笔为临界笔（lower ≤ usd &lt; upper）时，检查任一包含当前笔 tradeDate 的
 * windowDays 连续窗口内临界笔数是否 ≥ minCount。对乱序到达安全：最后到达的一笔必能触发。
 */
@Component
public class StructuringRule implements MonitoringRule {
    @Override public RuleCode code() { return RuleCode.STRUCT; }

    @Override
    public Optional<RuleResult> evaluate(RuleContext ctx, Map<String, Object> params) {
        BigDecimal lower = RuleParamsValidator.decimal(params, "lower");
        BigDecimal upper = RuleParamsValidator.decimal(params, "upper");
        int windowDays = RuleParamsValidator.integer(params, "windowDays");
        int minCount = RuleParamsValidator.integer(params, "minCount");

        TxnFacts current = ctx.current();
        if (!borderline(current, lower, upper)) return Optional.empty();

        LocalDate t = current.tradeDate();
        int span = windowDays - 1;
        List<TxnFacts> candidates = ctx.subjectTxnsBetween(t.minusDays(span), t.plusDays(span)).stream()
                .filter(x -> borderline(x, lower, upper))
                .toList();

        List<TxnFacts> best = List.of();
        for (int i = 0; i <= span; i++) {
            LocalDate start = t.minusDays(span - i);
            LocalDate end = start.plusDays(span);
            List<TxnFacts> window = new ArrayList<>();
            for (TxnFacts x : candidates) {
                if (!x.tradeDate().isBefore(start) && !x.tradeDate().isAfter(end)) window.add(x);
            }
            if (window.size() > best.size()) best = window;  // 严格大于：并列取最早起点
        }
        if (best.size() < minCount) return Optional.empty();
        return Optional.of(new RuleResult(code(), best, Map.of(
                "lower", lower, "upper", upper, "windowDays", windowDays,
                "minCount", minCount, "count", best.size())));
    }

    private static boolean borderline(TxnFacts x, BigDecimal lower, BigDecimal upper) {
        return x.usdAmount().compareTo(lower) >= 0 && x.usdAmount().compareTo(upper) < 0;
    }
}
