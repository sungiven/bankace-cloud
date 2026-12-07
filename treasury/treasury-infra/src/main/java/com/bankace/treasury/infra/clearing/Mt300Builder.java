package com.bankace.treasury.infra.clearing;

import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.infra.trading.DealEntity;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Component;

/**
 * MT300 全文（本系统口径，spec §5.6.1a）：:82A: 我方、:87A: 对手；:32B: = 我行买入币种金额、:33B: = 我行卖出币种金额。
 * BUY（对手买 base）：我行买入 term A、卖出 base N；SELL 镜像。行分隔 CRLF。
 */
@Component
public class Mt300Builder {
    private static final String CRLF = "\r\n";
    private static final DateTimeFormatter YMD = DateTimeFormatter.BASIC_ISO_DATE;

    public String build(DealEntity d, String ownBic, String cpBic) {
        boolean buy = d.getSide() == Side.BUY;
        String boughtCcy = buy ? d.getTermCcy() : d.getBaseCcy();
        BigDecimal bought = buy ? d.getCounterAmount() : d.getNotional();
        String soldCcy = buy ? d.getBaseCcy() : d.getTermCcy();
        BigDecimal sold = buy ? d.getNotional() : d.getCounterAmount();

        return "{1:F01" + ownBic + "XXXX0000000000}"
                + "{2:I300" + cpBic + "XXXXN}"
                + "{4:" + CRLF
                + ":15A:" + CRLF
                + ":20:" + d.getDealNo() + CRLF
                + ":22A:NEWT" + CRLF
                + ":82A:" + ownBic + CRLF
                + ":87A:" + cpBic + CRLF
                + ":15B:" + CRLF
                + ":30T:" + d.getTradeDate().format(YMD) + CRLF
                + ":30V:" + d.getValueDate().format(YMD) + CRLF
                + ":36:" + SwiftFormat.rate(d.getClientRate()) + CRLF
                + ":32B:" + boughtCcy + SwiftFormat.amount(bought) + CRLF
                + ":33B:" + soldCcy + SwiftFormat.amount(sold) + CRLF
                + "-}";
    }
}
