package com.bankace.treasury.infra.monolith;

import com.bankace.core.model.Money;
import com.bankace.treasury.application.port.AccountingPort;
import com.bankace.treasury.domain.DealNo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 会计适配器。会计与资金同属"成交服务群"，两种形态都在进程内，故不加 topology 条件。
 * 示例仅打印；真实现写复式分录到本服务库。
 */
@Component
public class LocalAccountingAdapter implements AccountingPort {

    private static final Logger log = LoggerFactory.getLogger(LocalAccountingAdapter.class);

    @Override
    public void post(DealNo no, Money amount) {
        log.info("过复式分录 deal={} amount={} {}", no.value(), amount.amount(), amount.currency());
    }

    @Override
    public void reverse(DealNo no) {
        log.info("冲正分录 deal={}", no.value());
    }
}
