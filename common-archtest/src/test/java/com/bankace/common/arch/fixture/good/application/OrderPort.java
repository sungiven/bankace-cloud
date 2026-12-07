package com.bankace.common.arch.fixture.good.application;

import com.bankace.common.arch.fixture.good.domain.Order;

public interface OrderPort {
    void save(Order order);
}
