package com.bankace.treasury.infra.trading;

import com.bankace.treasury.infra.pricing.Side;
import com.bankace.treasury.infra.pricing.SpreadMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

public record QuoteRequest(@NotBlank String pair, @NotNull Side side, @NotNull BigDecimal notional,
        @NotNull SpreadMethod spreadMethod, @NotNull @DecimalMin("0") BigDecimal spreadValue,
        @NotBlank String counterpartyCode,
        @NotNull LocalDate valueDate, String contractNo) {

    /** 要素指纹：规范化后拼接所有字段（BigDecimal 去尾零；空合同号视为空串）。 */
    public String fingerprint() {
        return String.join("|", pair, String.valueOf(side), plain(notional), String.valueOf(spreadMethod),
                plain(spreadValue), counterpartyCode, String.valueOf(valueDate),
                contractNo == null ? "" : contractNo.trim());
    }

    private static String plain(BigDecimal v) {
        return v == null ? "" : v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }
}
