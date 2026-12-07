package com.bankace.treasury.infra.monolith;

import com.bankace.treasury.application.command.LimitResult;
import com.bankace.treasury.application.command.ReserveLimitCommand;
import com.bankace.treasury.application.port.LimitPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 单体适配器：进程内直接完成占额。
 * 真·单体中会注入限额模块的本地 Bean；此处内置简单规则作演示。
 */
@Component
@ConditionalOnProperty(name = "app.topology", havingValue = "monolith", matchIfMissing = true)
public class LocalLimitAdapter implements LimitPort {

    private static final BigDecimal SINGLE_DEAL_CAP = new BigDecimal("50000000");

    @Override
    public LimitResult reserve(ReserveLimitCommand cmd) {
        boolean ok = cmd.usdEquivalent().amount().compareTo(SINGLE_DEAL_CAP) < 0;
        return new LimitResult(ok, ok ? "ok" : "超出单笔上限 " + SINGLE_DEAL_CAP);
    }
}
