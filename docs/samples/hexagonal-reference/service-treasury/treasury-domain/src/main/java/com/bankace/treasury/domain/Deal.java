package com.bankace.treasury.domain;

import com.bankace.core.model.Money;

/**
 * 成交聚合根。纯业务，零框架依赖——两种部署形态下完全复用。
 */
public class Deal {

    private final DealNo no;
    private final String counterparty;
    private final Money amount;
    private final Money usdEquivalent;
    private DealStatus status;

    public Deal(DealNo no, String counterparty, Money amount, Money usdEquivalent, DealStatus status) {
        this.no = no;
        this.counterparty = counterparty;
        this.amount = amount;
        this.usdEquivalent = usdEquivalent;
        this.status = status;
    }

    /** 业务规则：只有待处理成交可被确认。 */
    public void confirm() {
        if (status != DealStatus.PENDING) {
            throw new IllegalStateException("只能确认待处理成交，当前状态=" + status);
        }
        this.status = DealStatus.CONFIRMED;
    }

    /** 冲正：供分布式形态下 Saga 补偿调用。 */
    public void reverse() {
        this.status = DealStatus.REVERSED;
    }

    public DealNo no() { return no; }
    public String counterparty() { return counterparty; }
    public Money amount() { return amount; }
    public Money usdEquivalent() { return usdEquivalent; }
    public DealStatus status() { return status; }
}
