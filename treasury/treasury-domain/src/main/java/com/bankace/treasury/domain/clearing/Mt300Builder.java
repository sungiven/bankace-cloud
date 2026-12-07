package com.bankace.treasury.domain.clearing;

import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.deal.Deal;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

/**
 * MT300 全文（本系统口径，spec §5.6.1a）：:82A: 我方、:87A: 对手；:32B: = 我行买入币种金额、:33B: = 我行卖出币种金额。
 * BUY（对手买 base）：我行买入 term A、卖出 base N；SELL 镜像。行分隔 CRLF。
 * <p>非 final：由基础设施注册为 Bean（测试可 spy 以模拟级联中途失败）。
 */
public class Mt300Builder {
    private static final String CRLF = "\r\n";
    private static final DateTimeFormatter YMD = DateTimeFormatter.BASIC_ISO_DATE;

    public String build(Deal d, String ownBic, String cpBic) {
        boolean buy = d.side() == Side.BUY;
        String boughtCcy = buy ? d.termCcy() : d.baseCcy();
        BigDecimal bought = buy ? d.counterAmount() : d.notional();
        String soldCcy = buy ? d.baseCcy() : d.termCcy();
        BigDecimal sold = buy ? d.notional() : d.counterAmount();

        return "{1:F01" + ownBic + "XXXX0000000000}"
                + "{2:I300" + cpBic + "XXXXN}"
                + "{4:" + CRLF
                + ":15A:" + CRLF
                + ":20:" + d.dealNo() + CRLF
                + ":22A:NEWT" + CRLF
                + ":82A:" + ownBic + CRLF
                + ":87A:" + cpBic + CRLF
                + ":15B:" + CRLF
                + ":30T:" + d.tradeDate().format(YMD) + CRLF
                + ":30V:" + d.valueDate().format(YMD) + CRLF
                + ":36:" + SwiftFormat.rate(d.clientRate()) + CRLF
                + ":32B:" + boughtCcy + SwiftFormat.amount(bought) + CRLF
                + ":33B:" + soldCcy + SwiftFormat.amount(sold) + CRLF
                + "-}";
    }
}
