package com.bankace.treasury.domain.limits;

import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 限额线（USD 计）与校验规则：占用后 (used + usdEq) ≥ limit → BLOCK；≥ 80% → WARN。
 * 未配置限额行视为不可交易（fail-closed），见 {@link #notConfigured}。
 */
public record LimitLine(Long id, LimitLevel level, String refKey, String name, BigDecimal limitAmount,
        BigDecimal usedAmount) {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal WARN_RATIO = new BigDecimal("0.8");

    public LimitKey key() {
        return new LimitKey(level, refKey);
    }

    /** 占用后的已用额度。 */
    public BigDecimal after(BigDecimal usdEq) {
        return usedAmount.add(usdEq);
    }

    /** 占用后是否达到 100%（含）。 */
    public boolean wouldExceed(BigDecimal usdEq) {
        return after(usdEq).compareTo(limitAmount) >= 0;
    }

    /** 扣减后的限额线。 */
    public LimitLine consume(BigDecimal usdEq) {
        return new LimitLine(id, level, refKey, name, limitAmount, usedAmount.add(usdEq));
    }

    /** 成交前检查：BLOCK（≥100%）、WARN（≥80%）或无结果；details 含 level/refKey/used/after/limit/ratio（ratio 两位小数）。 */
    public Optional<CheckResult> preTradeCheck(BigDecimal usdEq) {
        BigDecimal after = after(usdEq);
        BigDecimal ratio = after.multiply(HUNDRED).divide(limitAmount, 2, RoundingMode.HALF_UP);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("level", level.name());
        d.put("refKey", refKey);
        d.put("used", usedAmount);
        d.put("after", after);
        d.put("limit", limitAmount);
        d.put("ratio", ratio);
        if (after.compareTo(limitAmount) >= 0) {
            return Optional.of(new CheckResult(CheckCode.LIMIT_EXCEEDED, CheckLevel.BLOCK,
                    name + " 限额占用将达到 100%", d));
        } else if (after.compareTo(limitAmount.multiply(WARN_RATIO)) >= 0) {
            return Optional.of(new CheckResult(CheckCode.LIMIT_WARNING, CheckLevel.WARN,
                    name + " 限额占用将达到 80% 以上", d));
        }
        return Optional.empty();
    }

    /** 占用时超限的 BLOCK 结果（details 含 level/refKey/used/after/limit，不含 ratio）。 */
    public CheckResult exceededOnConsume(BigDecimal usdEq) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("level", level.name());
        d.put("refKey", refKey);
        d.put("used", usedAmount);
        d.put("after", after(usdEq));
        d.put("limit", limitAmount);
        return new CheckResult(CheckCode.LIMIT_EXCEEDED, CheckLevel.BLOCK, name + " 限额占用将达到 100%", d);
    }

    /** 某层未配置限额行的 BLOCK 结果（fail-closed）。 */
    public static CheckResult notConfigured(LimitKey k) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("level", k.level().name());
        d.put("refKey", k.refKey());
        d.put("configured", false);
        return new CheckResult(CheckCode.LIMIT_EXCEEDED, CheckLevel.BLOCK, k.level() + "/" + k.refKey() + " 未配置限额", d);
    }
}
