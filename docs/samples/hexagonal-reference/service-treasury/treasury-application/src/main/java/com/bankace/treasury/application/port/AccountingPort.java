package com.bankace.treasury.application.port;

import com.bankace.core.model.Money;
import com.bankace.treasury.domain.DealNo;

/**
 * 会计端口。post 正向过账，reverse 冲正（供分布式形态 Saga 补偿）。
 * 预留补偿接口是"可演进"的关键——否则拆微服务时成交链要重写。
 */
public interface AccountingPort {
    void post(DealNo no, Money amount);
    void reverse(DealNo no);
}
