package com.bankace.treasury.infra.web;

import com.bankace.treasury.application.deal.DealDetails;
import com.bankace.treasury.domain.deal.Deal;
import com.bankace.treasury.domain.deal.DealAudit;
import com.bankace.treasury.domain.deal.DealStatus;
import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 成交报文（组件名即 JSON 字段名）。 */
public record DealView(String dealNo, String product, Side side, String pair, String baseCcy, String termCcy,
        BigDecimal notional, BigDecimal mid, BigDecimal bid, BigDecimal offer, SpreadMethod spreadMethod,
        BigDecimal spreadValue, BigDecimal effectiveSpread, BigDecimal clientRate, BigDecimal counterAmount,
        BigDecimal spreadIncome, BigDecimal deviationPct, BigDecimal usdEquivalent, String counterpartyCode,
        LocalDate tradeDate, LocalDate valueDate, String book, String contractNo, String deviationReason,
        String screeningResult, DealStatus status, String makerId, String makerName, String checkerId,
        String checkerName, Instant approvedAt, String rejectReason, Instant createdAt, List<DealAuditView> audit) {

    public record DealAuditView(Instant at, String userId, String userName, String role, String action,
            String comment) {}

    public static DealView of(DealDetails details) {
        return of(details.deal(), details.audit());
    }

    public static DealView of(Deal d, List<DealAudit> audit) {
        return new DealView(d.dealNo(), d.product(), d.side(), d.pair(), d.baseCcy(), d.termCcy(),
                d.notional(), d.mid(), d.bid(), d.offer(), d.spreadMethod(), d.spreadValue(),
                d.effectiveSpread(), d.clientRate(), d.counterAmount(), d.spreadIncome(),
                d.deviationPct(), d.usdEquivalent(), d.counterpartyCode(), d.tradeDate(),
                d.valueDate(), d.book(), d.contractNo(), d.deviationReason(), d.screeningResult(),
                d.status(), d.makerId(), d.makerName(), d.checkerId(), d.checkerName(),
                d.approvedAt(), d.rejectReason(), d.createdAt(),
                audit.stream().map(a -> new DealAuditView(a.at(), a.userId(), a.userName(), a.role(),
                        a.action(), a.comment())).toList());
    }
}
