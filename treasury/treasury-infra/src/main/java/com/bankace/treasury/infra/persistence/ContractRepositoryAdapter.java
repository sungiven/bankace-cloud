package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.port.ContractDealLinkRepository;
import com.bankace.treasury.application.port.ContractRepository;
import com.bankace.treasury.domain.contracts.ContractDealLink;
import com.bankace.treasury.domain.contracts.PurposeContract;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用途合同与合同—成交关联的 JPA 实现。{@link #save} 改写持久化上下文中（已加锁）的实体，提交时落库；
 * 关联用 {@code persist} 插入（主键已赋值，不先 select）。
 */
@Repository
class ContractRepositoryAdapter implements ContractRepository, ContractDealLinkRepository {
    private final PurposeContractJpaRepository contracts;
    private final ContractDealLinkJpaRepository links;
    private final EntityManager em;

    ContractRepositoryAdapter(PurposeContractJpaRepository contracts, ContractDealLinkJpaRepository links,
            EntityManager em) {
        this.contracts = contracts;
        this.links = links;
        this.em = em;
    }

    @Override
    public Optional<PurposeContract> findByNo(String contractNo) {
        return contracts.findById(contractNo).map(this::toDomain);
    }

    @Override
    public Optional<PurposeContract> findForUpdate(String contractNo) {
        return contracts.findForUpdate(contractNo).map(this::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(PurposeContract contract) {
        contracts.findById(contract.contractNo())
                .orElseThrow(() -> new IllegalStateException("合同不存在: " + contract.contractNo()))
                .setUsedUsd(contract.usedUsd());
    }

    @Override
    public List<PurposeContract> findAllOrderByNo() {
        return contracts.findAll(Sort.by("contractNo")).stream().map(this::toDomain).toList();
    }

    @Override
    public void insert(ContractDealLink link) {
        em.persist(new ContractDealLinkEntity(link.contractNo(), link.dealNo(), link.amountUsd()));
    }

    @Override
    public List<ContractDealLink> findAllOrderByContractNoAndDealNo() {
        return links.findAll(Sort.by("contractNo", "dealNo")).stream()
                .map(l -> new ContractDealLink(l.getContractNo(), l.getDealNo(), l.getAmountUsd())).toList();
    }

    private PurposeContract toDomain(PurposeContractEntity e) {
        return new PurposeContract(e.getContractNo(), e.getCounterpartyCode(), e.getPurposeCode(), e.getPurposeName(),
                e.getStatus(), e.getAmountUsd(), e.getUsedUsd());
    }
}
