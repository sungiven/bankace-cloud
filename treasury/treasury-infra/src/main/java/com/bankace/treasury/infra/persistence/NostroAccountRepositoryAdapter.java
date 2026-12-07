package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.port.NostroAccountRepository;
import com.bankace.treasury.domain.refdata.NostroAccount;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Nostro 账户的 JPA 实现；{@link #save} 改写持久化上下文中（已加锁）的实体，提交时落库。 */
@Repository
class NostroAccountRepositoryAdapter implements NostroAccountRepository {
    private final NostroAccountJpaRepository jpa;

    NostroAccountRepositoryAdapter(NostroAccountJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<NostroAccount> findForUpdate(String currency) {
        return jpa.findForUpdate(currency).map(this::toDomain);
    }

    @Override
    public List<NostroAccount> findAllOrderByCurrency() {
        return jpa.findAll(Sort.by("currency")).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(NostroAccount account) {
        jpa.findById(account.currency())
                .orElseThrow(() -> new IllegalStateException("Nostro 账户未配置: " + account.currency()))
                .setBalance(account.balance());
    }

    private NostroAccount toDomain(NostroAccountEntity e) {
        return new NostroAccount(e.getCurrency(), e.getCorrespondent(), e.getAccountNo(), e.getBalance());
    }
}
