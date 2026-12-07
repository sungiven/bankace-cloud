package com.bankace.treasury.infra.pricing;

import static com.bankace.common.money.Money.RATE_SCALE;

import com.bankace.common.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** 点差定价引擎（无状态纯函数，公式见 spec §5.6.2）。 */
@Component
public class PricingEngine {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public PricingResult price(PricingRequest r) {
        Objects.requireNonNull(r, "request");
        Objects.requireNonNull(r.mid(), "mid");
        Objects.requireNonNull(r.pip(), "pip");
        Objects.requireNonNull(r.side(), "side");
        Objects.requireNonNull(r.notional(), "notional");
        Objects.requireNonNull(r.method(), "method");
        Objects.requireNonNull(r.spreadValue(), "spreadValue");
        Objects.requireNonNull(r.baseUsdPer(), "baseUsdPer");
        if (r.mid().signum() <= 0) throw new IllegalArgumentException("mid 必须 > 0");

        BigDecimal mid = r.mid();
        BigDecimal half = r.pip().multiply(BigDecimal.valueOf(r.oneSidePips()));
        BigDecimal bid = scale(mid.subtract(half));
        BigDecimal offer = scale(mid.add(half));
        BigDecimal spread = scale(r.method() == SpreadMethod.PIPS
                ? r.spreadValue().multiply(r.pip())
                : r.spreadValue().multiply(mid).divide(HUNDRED, RATE_SCALE + 4, RoundingMode.HALF_UP));
        BigDecimal client = scale(r.side() == Side.BUY ? offer.add(spread) : bid.subtract(spread));
        BigDecimal counter = Money.round(r.notional().multiply(client), r.termCcy());
        BigDecimal income = Money.round(spread.multiply(r.notional()), r.termCcy());
        // 点差收入不得为负。名义 ≤ 0 由成交前检查 NOTIONAL_NOT_POSITIVE 拦截（须能返回检查结果而非 500），
        // 因此这里按点差符号判定：spread ≥ 0 且 notional ≥ 0 ⇒ income ≥ 0。
        if (spread.signum() < 0 || (r.notional().signum() >= 0 && income.signum() < 0)) {
            throw new IllegalArgumentException("点差收入不得为负: spread=" + spread.toPlainString()
                    + ", income=" + income.toPlainString());
        }
        BigDecimal deviation = client.subtract(mid).abs().multiply(HUNDRED)
                .divide(mid, 4, RoundingMode.HALF_UP);
        BigDecimal usd = Money.round(r.notional().multiply(r.baseUsdPer()), "USD");
        return new PricingResult(scale(mid), bid, offer, spread, client, counter, income, deviation, usd);
    }

    private static BigDecimal scale(BigDecimal v) {
        return v.setScale(RATE_SCALE, RoundingMode.HALF_UP);
    }
}
