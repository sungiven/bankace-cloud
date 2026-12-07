package com.bankace.treasury.infra;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("bankace")
public class TreasuryProperties {
    private LocalDate businessDate;
    private String ownBic = "BKACKZKA";
    private String baseCurrency = "USD";
    private BigDecimal contractThresholdUsd = new BigDecimal("50000");

    public LocalDate getBusinessDate() { return businessDate; }
    public void setBusinessDate(LocalDate businessDate) { this.businessDate = businessDate; }
    public String getOwnBic() { return ownBic; }
    public void setOwnBic(String ownBic) { this.ownBic = ownBic; }
    public String getBaseCurrency() { return baseCurrency; }
    public void setBaseCurrency(String baseCurrency) { this.baseCurrency = baseCurrency; }
    public BigDecimal getContractThresholdUsd() { return contractThresholdUsd; }
    public void setContractThresholdUsd(BigDecimal v) { this.contractThresholdUsd = v; }
}
