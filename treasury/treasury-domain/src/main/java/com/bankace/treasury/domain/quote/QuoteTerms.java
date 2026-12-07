package com.bankace.treasury.domain.quote;

import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 报价要素（取价请求 / 成交提交所引用的报价内容）。组件名即报价存储 JSON 中 request 对象的字段名。 */
public record QuoteTerms(String pair, Side side, BigDecimal notional, SpreadMethod spreadMethod,
        BigDecimal spreadValue, String counterpartyCode, LocalDate valueDate, String contractNo) {

    /** 要素指纹：规范化后拼接所有字段（BigDecimal 去尾零；空合同号视为空串）。 */
    public String fingerprint() {
        return String.join("|", pair, String.valueOf(side), plain(notional), String.valueOf(spreadMethod),
                plain(spreadValue), counterpartyCode, String.valueOf(valueDate),
                contractNo == null ? "" : contractNo.trim());
    }

    /** 同一要素、换一个合同号。 */
    public QuoteTerms withContractNo(String c) {
        return new QuoteTerms(pair, side, notional, spreadMethod, spreadValue, counterpartyCode, valueDate, c);
    }

    private static String plain(BigDecimal v) {
        return v == null ? "" : v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }
}
