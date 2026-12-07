package com.bankace.treasury.infra.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

/** 合同—成交关联（批准时回填）。 */
@Entity
@Table(schema = "treasury", name = "contract_deal_link")
@IdClass(ContractDealLinkEntity.Key.class)
public class ContractDealLinkEntity {
    @Id
    private String contractNo;
    @Id
    private String dealNo;
    private BigDecimal amountUsd;

    protected ContractDealLinkEntity() {}

    public ContractDealLinkEntity(String contractNo, String dealNo, BigDecimal amountUsd) {
        this.contractNo = contractNo;
        this.dealNo = dealNo;
        this.amountUsd = amountUsd;
    }

    public String getContractNo() { return contractNo; }
    public String getDealNo() { return dealNo; }
    public BigDecimal getAmountUsd() { return amountUsd; }

    public static class Key implements Serializable {
        private String contractNo;
        private String dealNo;

        public Key() {}
        public Key(String contractNo, String dealNo) {
            this.contractNo = contractNo;
            this.dealNo = dealNo;
        }

        @Override public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(contractNo, k.contractNo) && Objects.equals(dealNo, k.dealNo);
        }
        @Override public int hashCode() { return Objects.hash(contractNo, dealNo); }
    }
}
