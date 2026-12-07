package com.bankace.treasury.application.contracts;

import com.bankace.common.error.BusinessException;
import com.bankace.treasury.application.port.ContractDealLinkRepository;
import com.bankace.treasury.application.port.ContractRepository;
import com.bankace.treasury.domain.check.CheckCode;
import com.bankace.treasury.domain.check.CheckLevel;
import com.bankace.treasury.domain.check.CheckResult;
import com.bankace.treasury.domain.check.TreasuryErrorCode;
import com.bankace.treasury.domain.contracts.ContractDealLink;
import com.bankace.treasury.domain.contracts.PurposeContract;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 用途合同查询与购汇合同额度回填：锁行、used_usd += usdEq、插入合同—成交关联。 */
@Service
public class ContractService {
    /** 合同及其关联成交号（按成交号升序）。 */
    public record ContractWithDeals(PurposeContract contract, List<String> dealNos) {}

    private final ContractRepository contracts;
    private final ContractDealLinkRepository links;

    public ContractService(ContractRepository contracts, ContractDealLinkRepository links) {
        this.contracts = contracts;
        this.links = links;
    }

    /** 不加锁读取。 */
    public Optional<PurposeContract> find(String contractNo) {
        return contracts.findByNo(contractNo);
    }

    /** 全部合同（合同号升序）及其关联成交号（只读视图）。 */
    public List<ContractWithDeals> listWithDeals() {
        Map<String, List<String>> byContract = new TreeMap<>();
        for (ContractDealLink l : links.findAllOrderByContractNoAndDealNo()) {
            byContract.computeIfAbsent(l.contractNo(), k -> new ArrayList<>()).add(l.dealNo());
        }
        return contracts.findAllOrderByNo().stream()
                .map(c -> new ContractWithDeals(c, byContract.getOrDefault(c.contractNo(), List.of())))
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public PurposeContract lock(String contractNo) {
        return contracts.findForUpdate(contractNo).orElseThrow(() ->
                new BusinessException(TreasuryErrorCode.UNKNOWN_REFERENCE, "未知合同: " + contractNo));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void consume(String contractNo, String dealNo, BigDecimal usdEq) {
        PurposeContract c = lock(contractNo);
        if (c.available().compareTo(usdEq) < 0) {
            throw new BusinessException(TreasuryErrorCode.PRE_TRADE_BLOCKED, "批准复检未通过",
                    List.of(new CheckResult(CheckCode.CONTRACT_REQUIRED, CheckLevel.BLOCK, "合同可用额度不足",
                            Map.of("contractNo", contractNo, "available", c.available(), "usdEquivalent", usdEq))));
        }
        contracts.save(c.consume(usdEq));
        links.insert(new ContractDealLink(contractNo, dealNo, usdEq));
    }
}
