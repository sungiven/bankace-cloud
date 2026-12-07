package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.deal.Deal;

/**
 * 出站端口：成交领域事件。调用方必须在事务内调用（与成交状态变更同一事务），事件随事务提交才对外可见；
 * 同一成交的事件由成交行锁串行化，保证按成交号的顺序。
 */
public interface DealEventPort {
    void submitted(Deal deal);

    void rejected(Deal deal);

    void booked(Deal deal, int journalLines, String mt300Ref);
}
