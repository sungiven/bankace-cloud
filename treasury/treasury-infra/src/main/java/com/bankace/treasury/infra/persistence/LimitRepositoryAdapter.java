package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.application.port.LimitRepository;
import com.bankace.treasury.application.port.LimitUsageRepository;
import com.bankace.treasury.domain.limits.LimitKey;
import com.bankace.treasury.domain.limits.LimitLine;
import com.bankace.treasury.domain.limits.LimitUsage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 限额线与占用流水的 JPA 实现；{@link #save(LimitLine)} 改写持久化上下文中（已加锁）的实体，提交时落库。 */
@Repository
class LimitRepositoryAdapter implements LimitRepository, LimitUsageRepository {
    private final LimitLineJpaRepository lines;
    private final LimitUsageJpaRepository usages;

    LimitRepositoryAdapter(LimitLineJpaRepository lines, LimitUsageJpaRepository usages) {
        this.lines = lines;
        this.usages = usages;
    }

    @Override
    public Optional<LimitLine> findByKey(LimitKey key) {
        return lines.findByLevelAndRefKey(key.level(), key.refKey()).map(this::toDomain);
    }

    @Override
    public Optional<Long> findIdByKey(LimitKey key) {
        return lines.findIdByLevelAndRefKey(key.level(), key.refKey());
    }

    @Override
    public Optional<LimitLine> findByIdForUpdate(Long id) {
        return lines.findByIdForUpdate(id).map(this::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(LimitLine line) {
        lines.findById(line.id())
                .orElseThrow(() -> new IllegalStateException("限额线不存在: " + line.id()))
                .setUsedAmount(line.usedAmount());
    }

    @Override
    public List<LimitLine> findAllOrderById() {
        return lines.findAll(Sort.by("id")).stream().map(this::toDomain).toList();
    }

    @Override
    public void save(LimitUsage usage) {
        usages.save(new LimitUsageEntity(usage.limitId(), usage.dealNo(), usage.amount(), usage.usageType()));
    }

    private LimitLine toDomain(LimitLineEntity e) {
        return new LimitLine(e.getId(), e.getLevel(), e.getRefKey(), e.getName(), e.getLimitAmount(),
                e.getUsedAmount());
    }
}
