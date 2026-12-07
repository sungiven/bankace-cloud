package com.bankace.treasury.domain.contracts;

import java.math.BigDecimal;
import java.util.List;

/** 用途合同（购汇合同台账，USD 计额度）。 */
public record PurposeContract(String contractNo, String counterpartyCode, String purposeCode, String purposeName,
        String status, BigDecimal amountUsd, BigDecimal usedUsd) {
    static final List<String> USABLE_STATUSES = List.of("REGISTERED", "VERIFIED");

    public BigDecimal available() {
        return amountUsd.subtract(usedUsd);
    }

    /** 合同对该对手、该 USD 金额不可用的原因；可用时返回 null。按 归属 → 状态 → 可用额度 顺序判定。 */
    public String unavailableReason(String counterpartyCode, BigDecimal usdEq) {
        if (!this.counterpartyCode.equals(counterpartyCode)) return "合同不属于该对手";
        if (!USABLE_STATUSES.contains(status)) return "合同状态不可用: " + status;
        if (available().compareTo(usdEq) < 0) return "合同可用额度不足";
        return null;
    }

    /** 回填占用后的合同。 */
    public PurposeContract consume(BigDecimal usdEq) {
        return new PurposeContract(contractNo, counterpartyCode, purposeCode, purposeName, status, amountUsd,
                usedUsd.add(usdEq));
    }
}
