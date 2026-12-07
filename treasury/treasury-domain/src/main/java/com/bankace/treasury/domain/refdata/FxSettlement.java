package com.bankace.treasury.domain.refdata;

import com.bankace.treasury.domain.pricing.Side;
import java.math.BigDecimal;

/**
 * 一笔即期成交对对手结算余额的影响：BUY 对手付 term（对价 A）、收 base（名义 N）；SELL 付 base（N）、收 term（A）。
 */
public record FxSettlement(String counterpartyCode, Side side, String baseCcy, String termCcy, BigDecimal notional,
        BigDecimal counterAmount) {

    public String payCcy() {
        return side == Side.BUY ? termCcy : baseCcy;
    }

    public BigDecimal payAmount() {
        return side == Side.BUY ? counterAmount : notional;
    }

    public String receiveCcy() {
        return side == Side.BUY ? baseCcy : termCcy;
    }

    public BigDecimal receiveAmount() {
        return side == Side.BUY ? notional : counterAmount;
    }
}
