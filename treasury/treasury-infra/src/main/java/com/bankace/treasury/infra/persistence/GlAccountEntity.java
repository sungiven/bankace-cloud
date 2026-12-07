package com.bankace.treasury.infra.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(schema = "treasury", name = "gl_account")
@IdClass(GlAccountEntity.Key.class)
public class GlAccountEntity {
    @Id
    private String code;
    @Id
    private String currency;
    private String name;
    private String normalSide;

    protected GlAccountEntity() {}

    public String getCode() { return code; }
    public String getCurrency() { return currency; }
    public String getName() { return name; }
    public String getNormalSide() { return normalSide; }

    public static class Key implements Serializable {
        private String code;
        private String currency;

        public Key() {}
        public Key(String code, String currency) {
            this.code = code;
            this.currency = currency;
        }

        @Override public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(code, k.code) && Objects.equals(currency, k.currency);
        }
        @Override public int hashCode() { return Objects.hash(code, currency); }
    }
}
