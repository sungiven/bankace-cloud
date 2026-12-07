package com.bankace.treasury.infra.limits;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.infra.trading.CheckCode;
import com.bankace.treasury.infra.trading.CheckLevel;
import com.bankace.treasury.infra.trading.CheckResult;
import com.bankace.treasury.infra.trading.TreasuryErrorCode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 限额占用。行锁按 limit_line.id 升序获取（全局固定顺序，防死锁）。 */
@Service
public class LimitService {
    public record LimitKey(LimitLevel level, String refKey) {}

    private final LimitRepository limits;
    private final LimitUsageRepository usages;

    public LimitService(LimitRepository limits, LimitUsageRepository usages) {
        this.limits = limits;
        this.usages = usages;
    }

    /** 即期占用层：集团 / 对手 / 产品（期限层仅远期 &gt; 1Y 占用，即期不占）。 */
    public static List<LimitKey> spotKeys(String counterpartyCode) {
        return List.of(new LimitKey(LimitLevel.GROUP, "FX_ALL"),
                new LimitKey(LimitLevel.COUNTERPARTY, counterpartyCode),
                new LimitKey(LimitLevel.PRODUCT, "SPOT"));
    }

    /** 按 id 升序加 PESSIMISTIC_WRITE 锁读取；任一层缺行 → BLOCK（fail-closed）。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LimitLineEntity> lock(List<LimitKey> keys) {
        List<Long> ids = new ArrayList<>();
        for (LimitKey k : keys) {
            Long id = limits.findIdByLevelAndRefKey(k.level(), k.refKey()).orElse(null);
            if (id == null) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("level", k.level().name());
                d.put("refKey", k.refKey());
                d.put("configured", false);
                throw exceeded(k.level() + "/" + k.refKey() + " 未配置限额", d);
            }
            ids.add(id);
        }
        List<LimitLineEntity> out = new ArrayList<>();
        ids.stream().distinct().sorted().forEach(id -> out.add(limits.findByIdForUpdate(id).orElseThrow()));
        return out;
    }

    /** 全部层校验通过后才扣减：(used + usdEq) / limit ≥ 1 → TRE-4221 LIMIT_EXCEEDED。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void consume(String dealNo, List<LimitKey> keys, BigDecimal usdEq) {
        List<LimitLineEntity> lines = lock(keys);
        for (LimitLineEntity l : lines) {
            BigDecimal after = l.getUsedAmount().add(usdEq);
            if (after.compareTo(l.getLimitAmount()) >= 0) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("level", l.getLevel().name());
                d.put("refKey", l.getRefKey());
                d.put("used", l.getUsedAmount());
                d.put("after", after);
                d.put("limit", l.getLimitAmount());
                throw exceeded(l.getName() + " 限额占用将达到 100%", d);
            }
        }
        for (LimitLineEntity l : lines) {
            l.setUsedAmount(l.getUsedAmount().add(usdEq));
            usages.save(new LimitUsageEntity(l.getId(), dealNo, usdEq, "CONSUME"));
        }
    }

    private static BusinessException exceeded(String msg, Map<String, Object> details) {
        return new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "批准复检未通过",
                List.of(new CheckResult(CheckCode.LIMIT_EXCEEDED, CheckLevel.BLOCK, msg, details)));
    }
}
