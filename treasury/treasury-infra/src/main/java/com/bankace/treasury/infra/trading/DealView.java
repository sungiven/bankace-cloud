package com.bankace.treasury.infra.trading;

import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record DealView(String dealNo, String product, Side side, String pair, String baseCcy, String termCcy,
        BigDecimal notional, BigDecimal mid, BigDecimal bid, BigDecimal offer, SpreadMethod spreadMethod,
        BigDecimal spreadValue, BigDecimal effectiveSpread, BigDecimal clientRate, BigDecimal counterAmount,
        BigDecimal spreadIncome, BigDecimal deviationPct, BigDecimal usdEquivalent, String counterpartyCode,
        LocalDate tradeDate, LocalDate valueDate, String book, String contractNo, String deviationReason,
        String screeningResult, DealStatus status, String makerId, String makerName, String checkerId,
        String checkerName, Instant approvedAt, String rejectReason, Instant createdAt, List<DealAuditView> audit) {

    public record DealAuditView(Instant at, String userId, String userName, String role, String action,
            String comment) {}

    public static DealView of(DealEntity d, List<DealAuditEntity> audit) {
        return new DealView(d.getDealNo(), d.getProduct(), d.getSide(), d.getPair(), d.getBaseCcy(), d.getTermCcy(),
                d.getNotional(), d.getMid(), d.getBid(), d.getOffer(), d.getSpreadMethod(), d.getSpreadValue(),
                d.getEffectiveSpread(), d.getClientRate(), d.getCounterAmount(), d.getSpreadIncome(),
                d.getDeviationPct(), d.getUsdEquivalent(), d.getCounterpartyCode(), d.getTradeDate(),
                d.getValueDate(), d.getBook(), d.getContractNo(), d.getDeviationReason(), d.getScreeningResult(),
                d.getStatus(), d.getMakerId(), d.getMakerName(), d.getCheckerId(), d.getCheckerName(),
                d.getApprovedAt(), d.getRejectReason(), d.getCreatedAt(),
                audit.stream().map(a -> new DealAuditView(a.getAt(), a.getUserId(), a.getUserName(), a.getRole(),
                        a.getAction(), a.getComment())).toList());
    }
}
