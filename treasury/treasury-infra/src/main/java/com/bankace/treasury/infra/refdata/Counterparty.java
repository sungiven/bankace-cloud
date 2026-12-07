package com.bankace.treasury.infra.refdata;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(schema = "treasury", name = "counterparty")
public class Counterparty {
    @Id
    private String code;
    private String name;
    private String bic;
    private boolean resident;

    protected Counterparty() {}

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getBic() { return bic; }
    public boolean isResident() { return resident; }
}
