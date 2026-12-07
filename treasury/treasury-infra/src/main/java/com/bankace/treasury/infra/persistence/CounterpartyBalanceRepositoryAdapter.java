package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.port.CounterpartyBalanceRepository;
import com.bankace.treasury.domain.refdata.CounterpartyBalance;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 对手结算余额的 JPA 实现。{@link #save} 改写持久化上下文中（已加锁）的实体，由事务提交时脏检查落库，
 * 与原先直接改实体一致；{@code @Version} 仍作兜底。
 */
@Repository
class CounterpartyBalanceRepositoryAdapter implements CounterpartyBalanceRepository {
    private final CounterpartyBalanceJpaRepository jpa;

    CounterpartyBalanceRepositoryAdapter(CounterpartyBalanceJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<CounterpartyBalance> find(String counterpartyCode, String currency) {
        return jpa.findById(new CounterpartyBalanceEntity.Key(counterpartyCode, currency)).map(this::toDomain);
    }

    @Override
    public Optional<CounterpartyBalance> findForUpdate(String counterpartyCode, String currency) {
        return jpa.findForUpdate(counterpartyCode, currency).map(this::toDomain);
    }

    @Override
    public void ensureExists(String counterpartyCode, String currency) {
        jpa.ensureExists(counterpartyCode, currency);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(CounterpartyBalance balance) {
        jpa.findById(new CounterpartyBalanceEntity.Key(balance.counterpartyCode(), balance.currency()))
                .orElseThrow(() -> new IllegalStateException(
                        "对手余额行不存在: " + balance.counterpartyCode() + "/" + balance.currency()))
                .setBalance(balance.balance());
    }

    private CounterpartyBalance toDomain(CounterpartyBalanceEntity e) {
        return new CounterpartyBalance(e.getCounterpartyCode(), e.getCurrency(), e.getBalance());
    }
}
