package com.bankace.treasury.infra.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;

@Entity
@Table(schema = "treasury", name = "holiday")
@IdClass(HolidayEntity.Key.class)
public class HolidayEntity {
    @Id
    private LocalDate holidayDate;
    @Id
    private String currency;   // '*' = 全部币种
    private String name;

    protected HolidayEntity() {}

    public LocalDate getHolidayDate() { return holidayDate; }
    public String getCurrency() { return currency; }
    public String getName() { return name; }

    public static class Key implements Serializable {
        private LocalDate holidayDate;
        private String currency;

        public Key() {}

        @Override public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(holidayDate, k.holidayDate) && Objects.equals(currency, k.currency);
        }
        @Override public int hashCode() { return Objects.hash(holidayDate, currency); }
    }
}
