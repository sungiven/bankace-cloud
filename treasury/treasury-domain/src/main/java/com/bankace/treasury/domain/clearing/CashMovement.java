package com.bankace.treasury.domain.clearing;

import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.pricing.Side;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

/**
 * 一笔即期成交对我行头寸与 Nostro 的同向变动（spec §5.6.1a）：BUY base −N、term +A；SELL base +N、term −A。
 */
public record CashMovement(String currency, BigDecimal delta) {

    /** 变动明细，顺序固定为 base、term。 */
    public static List<CashMovement> of(Deal d) {
        boolean buy = d.side() == Side.BUY;
        return List.of(
                new CashMovement(d.baseCcy(), buy ? d.notional().negate() : d.notional()),
                new CashMovement(d.termCcy(), buy ? d.counterAmount() : d.counterAmount().negate()));
    }

    /** 涉及币种，去重后按币种升序（全局加锁顺序）。 */
    public static List<String> lockOrder(Deal d) {
        return Stream.of(d.baseCcy(), d.termCcy()).distinct().sorted().toList();
    }
}
