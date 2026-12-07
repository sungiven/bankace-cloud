package com.bankace.treasury.infra.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(schema = "treasury", name = "counterparty")
public class CounterpartyEntity {
    @Id
    private String code;
    private String name;
    private String bic;
    private boolean resident;

    protected CounterpartyEntity() {}

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getBic() { return bic; }
    public boolean isResident() { return resident; }
}
