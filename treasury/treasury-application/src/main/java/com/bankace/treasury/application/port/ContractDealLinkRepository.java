package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.contracts.ContractDealLink;
import java.util.List;

/** 出站端口：合同—成交关联。 */
public interface ContractDealLinkRepository {
    /** 插入新关联（主键重复即失败）。 */
    void insert(ContractDealLink link);

    /** 全部关联，按 (合同号, 成交号) 升序。 */
    List<ContractDealLink> findAllOrderByContractNoAndDealNo();
}
