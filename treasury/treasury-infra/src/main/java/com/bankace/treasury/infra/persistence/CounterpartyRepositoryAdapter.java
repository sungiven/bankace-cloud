package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.port.CounterpartyRepository;
import com.bankace.treasury.domain.refdata.Counterparty;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** 交易对手的 JPA 实现。 */
@Repository
class CounterpartyRepositoryAdapter implements CounterpartyRepository {
    private final CounterpartyJpaRepository jpa;

    CounterpartyRepositoryAdapter(CounterpartyJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Counterparty> findByCode(String code) {
        return jpa.findById(code).map(c -> new Counterparty(c.getCode(), c.getName(), c.getBic(), c.isResident()));
    }
}
