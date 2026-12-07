package com.bankace.treasury.infra.persistence;

import com.bankace.core.model.Money;
import com.bankace.treasury.application.port.DealRepository;
import com.bankace.treasury.domain.Deal;
import com.bankace.treasury.domain.DealNo;
import com.bankace.treasury.domain.DealStatus;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 示例用内存仓储（便于零依赖运行）；生产替换为 JPA 适配器（DealJpaEntity + Spring Data）。
 * 内置一笔待处理成交 FX-2026-1248 作为演示种子。
 */
@Component
public class InMemoryDealRepository implements DealRepository {

    private final Map<String, Deal> store = new ConcurrentHashMap<>();

    public InMemoryDealRepository() {
        Deal seed = new Deal(
                new DealNo("FX-2026-1248"),
                "ACME Corp",
                Money.of("1000000", "EUR"),
                Money.of("1085000", "USD"),
                DealStatus.PENDING);
        store.put(seed.no().value(), seed);
    }

    @Override
    public Deal findByNo(DealNo no) {
        Deal deal = store.get(no.value());
        if (deal == null) {
            throw new IllegalArgumentException("成交不存在：" + no.value());
        }
        return deal;
    }

    @Override
    public void save(Deal deal) {
        store.put(deal.no().value(), deal);
    }
}
