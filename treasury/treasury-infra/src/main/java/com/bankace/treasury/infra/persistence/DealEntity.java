package com.bankace.treasury.infra.persistence;

import com.bankace.treasury.domain.pricing.Side;
import com.bankace.treasury.domain.pricing.SpreadMethod;
import com.bankace.treasury.domain.deal.DealStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(schema = "treasury", name = "deal")
public class DealEntity {
    @Id
    private String dealNo;
    private String product;
    @Enumerated(EnumType.STRING)
    private Side side;
    private String pair;
    private String baseCcy;
    private String termCcy;
    private BigDecimal notional;
    private BigDecimal mid;
    private BigDecimal bid;
    private BigDecimal offer;
    @Enumerated(EnumType.STRING)
    private SpreadMethod spreadMethod;
    private BigDecimal spreadValue;
    private BigDecimal effectiveSpread;
    private BigDecimal clientRate;
    private BigDecimal counterAmount;
    private BigDecimal spreadIncome;
    private BigDecimal deviationPct;
    private BigDecimal usdEquivalent;
    private String counterpartyCode;
    private LocalDate tradeDate;
    private LocalDate valueDate;
    private String book;
    private String contractNo;
    private String deviationReason;
    private String screeningResult = "NOT_PERFORMED";
    @Enumerated(EnumType.STRING)
    private DealStatus status;
    private String makerId;
    private String makerName;
    private String checkerId;
    private String checkerName;
    private Instant approvedAt;
    private String rejectReason;
    private Instant createdAt = Instant.now();
    @Version
    private long version;

    protected DealEntity() {}

    public DealEntity(String dealNo) { this.dealNo = dealNo; }

    public String getDealNo() { return dealNo; }
    public String getProduct() { return product; }
    public void setProduct(String v) { this.product = v; }
    public Side getSide() { return side; }
    public void setSide(Side v) { this.side = v; }
    public String getPair() { return pair; }
    public void setPair(String v) { this.pair = v; }
    public String getBaseCcy() { return baseCcy; }
    public void setBaseCcy(String v) { this.baseCcy = v; }
    public String getTermCcy() { return termCcy; }
    public void setTermCcy(String v) { this.termCcy = v; }
    public BigDecimal getNotional() { return notional; }
    public void setNotional(BigDecimal v) { this.notional = v; }
    public BigDecimal getMid() { return mid; }
    public void setMid(BigDecimal v) { this.mid = v; }
    public BigDecimal getBid() { return bid; }
    public void setBid(BigDecimal v) { this.bid = v; }
    public BigDecimal getOffer() { return offer; }
    public void setOffer(BigDecimal v) { this.offer = v; }
    public SpreadMethod getSpreadMethod() { return spreadMethod; }
    public void setSpreadMethod(SpreadMethod v) { this.spreadMethod = v; }
    public BigDecimal getSpreadValue() { return spreadValue; }
    public void setSpreadValue(BigDecimal v) { this.spreadValue = v; }
    public BigDecimal getEffectiveSpread() { return effectiveSpread; }
    public void setEffectiveSpread(BigDecimal v) { this.effectiveSpread = v; }
    public BigDecimal getClientRate() { return clientRate; }
    public void setClientRate(BigDecimal v) { this.clientRate = v; }
    public BigDecimal getCounterAmount() { return counterAmount; }
    public void setCounterAmount(BigDecimal v) { this.counterAmount = v; }
    public BigDecimal getSpreadIncome() { return spreadIncome; }
    public void setSpreadIncome(BigDecimal v) { this.spreadIncome = v; }
    public BigDecimal getDeviationPct() { return deviationPct; }
    public void setDeviationPct(BigDecimal v) { this.deviationPct = v; }
    public BigDecimal getUsdEquivalent() { return usdEquivalent; }
    public void setUsdEquivalent(BigDecimal v) { this.usdEquivalent = v; }
    public String getCounterpartyCode() { return counterpartyCode; }
    public void setCounterpartyCode(String v) { this.counterpartyCode = v; }
    public LocalDate getTradeDate() { return tradeDate; }
    public void setTradeDate(LocalDate v) { this.tradeDate = v; }
    public LocalDate getValueDate() { return valueDate; }
    public void setValueDate(LocalDate v) { this.valueDate = v; }
    public String getBook() { return book; }
    public void setBook(String v) { this.book = v; }
    public String getContractNo() { return contractNo; }
    public void setContractNo(String v) { this.contractNo = v; }
    public String getDeviationReason() { return deviationReason; }
    public void setDeviationReason(String v) { this.deviationReason = v; }
    public String getScreeningResult() { return screeningResult; }
    public void setScreeningResult(String v) { this.screeningResult = v; }
    public DealStatus getStatus() { return status; }
    public void setStatus(DealStatus v) { this.status = v; }
    public String getMakerId() { return makerId; }
    public void setMakerId(String v) { this.makerId = v; }
    public String getMakerName() { return makerName; }
    public void setMakerName(String v) { this.makerName = v; }
    public String getCheckerId() { return checkerId; }
    public void setCheckerId(String v) { this.checkerId = v; }
    public String getCheckerName() { return checkerName; }
    public void setCheckerName(String v) { this.checkerName = v; }
    public Instant getApprovedAt() { return approvedAt; }
    public void setApprovedAt(Instant v) { this.approvedAt = v; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String v) { this.rejectReason = v; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant v) { this.createdAt = v; }
    public long getVersion() { return version; }
}
