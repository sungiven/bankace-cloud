package com.bankace.treasury.domain.contracts;

import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.pricing.Side;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 购汇合同规则：居民对手买入非本币（base ≠ 本行基础货币）且 USD 等值超过阈值时，须引用本对手已登记/已核验且额度足够的合同。
 * 规则未触发时返回空（传入的合同号被忽略）。
 *
 * @param baseCurrency 本行基础货币（如 USD）
 * @param thresholdUsd 触发阈值（严格大于才触发）
 */
public record ContractRule(String baseCurrency, BigDecimal thresholdUsd) {

    public boolean isRequired(boolean residentCounterparty, Side side, String baseCcy, BigDecimal usdEq) {
        return residentCounterparty && side == Side.BUY && !baseCcy.equals(baseCurrency)
                && usdEq.compareTo(thresholdUsd) > 0;
    }

    /**
     * @param contract 引用的合同；未引用为 null
     * @return 触发时：CONTRACT_REQUIRED（BLOCK）或 CONTRACT_BACKFILL（WARN）；未触发时为空
     */
    public Optional<CheckResult> check(boolean residentCounterparty, String counterpartyCode, Side side,
            String baseCcy, BigDecimal usdEq, PurposeContract contract) {
        if (!isRequired(residentCounterparty, side, baseCcy, usdEq)) {
            return Optional.empty();
        }
        String reason = contract == null ? "居民对手购汇超过阈值，须引用已登记/已核验合同"
                : contract.unavailableReason(counterpartyCode, usdEq);
        if (reason != null) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("usdEquivalent", usdEq);
            d.put("thresholdUsd", thresholdUsd);
            if (contract != null) {
                d.put("contractNo", contract.contractNo());
                d.put("available", contract.available());
            }
            return Optional.of(new CheckResult(CheckCode.CONTRACT_REQUIRED, CheckLevel.BLOCK, reason, d));
        }
        return Optional.of(new CheckResult(CheckCode.CONTRACT_BACKFILL, CheckLevel.WARN,
                "引用合同 " + contract.contractNo() + "，批准时将回填合同台账",
                Map.of("contractNo", contract.contractNo(), "usdEquivalent", usdEq,
                        "available", contract.available())));
    }
}
