package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.port.PositionRepository;
import com.bankace.treasury.domain.clearing.Position;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 头寸的 JPA 实现。{@link #save} 改写持久化上下文中（已加锁）的实体，提交时脏检查落库（{@code @Version} 兜底），
 * 必须在事务内调用。
 */
@Repository
class PositionRepositoryAdapter implements PositionRepository {
    private final PositionJpaRepository jpa;

    PositionRepositoryAdapter(PositionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public void ensureExists(String currency) {
        jpa.ensureExists(currency);
    }

    @Override
    public Optional<Position> findForUpdate(String currency) {
        return jpa.findForUpdate(currency).map(PositionRepositoryAdapter::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Position position) {
        jpa.findById(position.currency())
                .orElseThrow(() -> new IllegalStateException("头寸行不存在: " + position.currency()))
                .setAmount(position.amount());
    }

    @Override
    public List<Position> findAllOrderByCurrency() {
        return jpa.findAll(Sort.by("currency")).stream().map(PositionRepositoryAdapter::toDomain).toList();
    }

    private static Position toDomain(PositionEntity e) {
        return new Position(e.getCurrency(), e.getAmount());
    }
}
