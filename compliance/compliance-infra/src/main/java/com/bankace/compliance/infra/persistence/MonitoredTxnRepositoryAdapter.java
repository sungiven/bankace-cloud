package com.bankace.compliance.infra.persistence;

import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.application.port.MonitoredTxnRepository;
import com.bankace.compliance.domain.monitoring.MonitoredTxn;
import com.bankace.compliance.domain.monitoring.TxnFacts;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

@Repository
class MonitoredTxnRepositoryAdapter implements MonitoredTxnRepository {
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("receivedAt"), Sort.Order.desc("id"));

    private final MonitoredTxnJpaRepository jpa;

    MonitoredTxnRepositoryAdapter(MonitoredTxnJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public boolean existsBySourceRef(String sourceRef) {
        return jpa.existsBySourceRef(sourceRef);
    }

    @Override
    public MonitoredTxn insert(MonitoredTxn txn) {
        return jpa.saveAndFlush(MonitoredTxnEntity.from(txn)).toDomain();
    }

    @Override
    public List<TxnFacts> findFacts(String subjectCode, LocalDate from, LocalDate to) {
        return jpa.findBySubjectCodeAndTradeDateBetweenOrderByTradeDateAscIdAsc(subjectCode, from, to).stream()
                .map(e -> e.toDomain().toFacts()).toList();
    }

    @Override
    public List<MonitoredTxn> findAllById(Collection<Long> ids) {
        return jpa.findAllById(ids).stream().map(MonitoredTxnEntity::toDomain).toList();
    }

    @Override
    public List<MonitoredTxn> search(String subjectCode, String sourceRef, PageQuery page) {
        return jpa.search(subjectCode, sourceRef, PageRequest.of(page.page(), page.size(), NEWEST_FIRST)).stream()
                .map(MonitoredTxnEntity::toDomain).toList();
    }
}
