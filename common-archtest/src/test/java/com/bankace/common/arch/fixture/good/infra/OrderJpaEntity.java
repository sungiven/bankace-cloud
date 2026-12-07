package com.bankace.common.arch.fixture.good.infra;

import com.bankace.common.arch.fixture.good.application.OrderPort;
import com.bankace.common.arch.fixture.good.domain.Order;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class OrderJpaEntity implements OrderPort {
    @Id
    private String id;

    @Override
    public void save(Order order) {
        this.id = order.id();
    }
}
