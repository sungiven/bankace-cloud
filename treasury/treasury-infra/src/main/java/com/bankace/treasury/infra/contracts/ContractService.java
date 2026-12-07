package com.bankace.treasury.infra.contracts;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.infra.trading.CheckCode;
import com.bankace.treasury.infra.trading.CheckLevel;
import com.bankace.treasury.infra.trading.CheckResult;
import com.bankace.treasury.infra.trading.TreasuryErrorCode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 购汇合同额度回填：锁行、used_usd += usdEq、插入合同—成交关联。 */
@Service
public class ContractService {
    private final ContractRepository contracts;
    private final EntityManager em;

    public ContractService(ContractRepository contracts, EntityManager em) {
        this.contracts = contracts;
        this.em = em;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public PurposeContractEntity lock(String contractNo) {
        return contracts.findForUpdate(contractNo).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知合同: " + contractNo));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void consume(String contractNo, String dealNo, BigDecimal usdEq) {
        PurposeContractEntity c = lock(contractNo);
        if (c.available().compareTo(usdEq) < 0) {
            throw new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "批准复检未通过",
                    List.of(new CheckResult(CheckCode.CONTRACT_REQUIRED, CheckLevel.BLOCK, "合同可用额度不足",
                            Map.of("contractNo", contractNo, "available", c.available(), "usdEquivalent", usdEq))));
        }
        c.setUsedUsd(c.getUsedUsd().add(usdEq));
        em.persist(new ContractDealLinkEntity(contractNo, dealNo, usdEq));
    }
}
