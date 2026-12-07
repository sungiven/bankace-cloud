package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.Deal;
import com.bankace.treasury.domain.DealNo;

/** 成交仓储端口。单体/微服务均由各自的持久化适配器实现（内存/JPA）。 */
public interface DealRepository {
    Deal findByNo(DealNo no);
    void save(Deal deal);
}
