package com.bankace.treasury.application.limits;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.application.port.LimitRepository;
import com.bankace.treasury.application.port.LimitUsageRepository;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.limits.LimitKey;
import com.bankace.treasury.domain.limits.LimitLine;
import com.bankace.treasury.domain.limits.LimitUsage;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 限额查询与占用。行锁按 limit_line.id 升序获取（全局固定顺序，防死锁）。 */
@Service
public class LimitService {
    private final LimitRepository limits;
    private final LimitUsageRepository usages;

    public LimitService(LimitRepository limits, LimitUsageRepository usages) {
        this.limits = limits;
        this.usages = usages;
    }

    /** 不加锁读取某层限额线（成交前检查用）。 */
    public Optional<LimitLine> find(LimitKey key) {
        return limits.findByKey(key);
    }

    /** 全部限额线，按 id 升序（只读视图）。 */
    public List<LimitLine> listAll() {
        return limits.findAllOrderById();
    }

    /** 按 id 升序加 PESSIMISTIC_WRITE 锁读取；任一层缺行 → BLOCK（fail-closed）。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LimitLine> lock(List<LimitKey> keys) {
        List<Long> ids = new ArrayList<>();
        for (LimitKey k : keys) {
            Long id = limits.findIdByKey(k).orElse(null);
            if (id == null) {
                throw blocked(LimitLine.notConfigured(k));
            }
            ids.add(id);
        }
        List<LimitLine> out = new ArrayList<>();
        ids.stream().distinct().sorted().forEach(id -> out.add(limits.findByIdForUpdate(id).orElseThrow()));
        return out;
    }

    /** 全部层校验通过后才扣减：(used + usdEq) / limit ≥ 1 → TRE-4221 LIMIT_EXCEEDED。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void consume(String dealNo, List<LimitKey> keys, BigDecimal usdEq) {
        List<LimitLine> lines = lock(keys);
        for (LimitLine l : lines) {
            if (l.wouldExceed(usdEq)) {
                throw blocked(l.exceededOnConsume(usdEq));
            }
        }
        for (LimitLine l : lines) {
            limits.save(l.consume(usdEq));
            usages.save(new LimitUsage(l.id(), dealNo, usdEq, LimitUsage.CONSUME));
        }
    }

    private static BusinessException blocked(CheckResult r) {
        return new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "批准复检未通过", List.of(r));
    }
}
