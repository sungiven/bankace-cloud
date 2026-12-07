package com.bankace.treasury.infra.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(schema = "treasury", name = "purpose_contract")
public class PurposeContractEntity {
    @Id
    private String contractNo;
    private String counterpartyCode;
    private String purposeCode;
    private String purposeName;
    private String status;
    private BigDecimal amountUsd;
    private BigDecimal usedUsd;
    @Version
    private long version;

    protected PurposeContractEntity() {}

    public String getContractNo() { return contractNo; }
    public String getCounterpartyCode() { return counterpartyCode; }
    public String getPurposeCode() { return purposeCode; }
    public String getPurposeName() { return purposeName; }
    public String getStatus() { return status; }
    public BigDecimal getAmountUsd() { return amountUsd; }
    public BigDecimal getUsedUsd() { return usedUsd; }
    public void setUsedUsd(BigDecimal usedUsd) { this.usedUsd = usedUsd; }
    public long getVersion() { return version; }
    public BigDecimal available() { return amountUsd.subtract(usedUsd); }
}
