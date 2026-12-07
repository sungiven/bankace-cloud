package com.bankace.treasury.application.usecase;

import com.bankace.core.event.DealBooked;
import com.bankace.treasury.application.command.ConfirmDealCommand;
import com.bankace.treasury.application.command.LimitResult;
import com.bankace.treasury.application.command.ReserveLimitCommand;
import com.bankace.treasury.application.port.AccountingPort;
import com.bankace.treasury.application.port.DealRepository;
import com.bankace.treasury.application.port.DomainEventPublisher;
import com.bankace.treasury.application.port.LimitPort;
import com.bankace.treasury.domain.Deal;
import com.bankace.treasury.domain.DealNo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 成交确认用例——本类是"业务写一次、两种部署复用"的核心。
 * 它只依赖端口接口，完全不知道占额/事件走本地还是跨网络。
 *
 * 事务：
 *  - 单体：@Transactional 覆盖占额/入账/改状态，强一致；
 *  - 微服务：仅覆盖本地 DB 写入，跨服务步骤由 Saga + 端口 reverse() 补偿兜底。
 */
@Service
public class ConfirmDealUseCase {

    private final DealRepository deals;
    private final LimitPort limitPort;
    private final AccountingPort accountingPort;
    private final DomainEventPublisher events;

    public ConfirmDealUseCase(DealRepository deals, LimitPort limitPort,
                              AccountingPort accountingPort, DomainEventPublisher events) {
        this.deals = deals;
        this.limitPort = limitPort;
        this.accountingPort = accountingPort;
        this.events = events;
    }

    @Transactional
    public void handle(ConfirmDealCommand cmd) {
        Deal deal = deals.findByNo(new DealNo(cmd.dealNo()));

        LimitResult lr = limitPort.reserve(
                new ReserveLimitCommand(deal.counterparty(), deal.usdEquivalent()));
        if (!lr.ok()) {
            throw new IllegalStateException("限额不足：" + lr.reason());
        }

        accountingPort.post(deal.no(), deal.amount());
        deal.confirm();
        deals.save(deal);

        events.publish(new DealBooked(deal.no().value(), deal.amount()));
    }
}
