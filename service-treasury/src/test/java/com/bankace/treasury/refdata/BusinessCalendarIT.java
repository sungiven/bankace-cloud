package com.bankace.treasury.refdata;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.treasury.AbstractTreasuryIT;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class BusinessCalendarIT extends AbstractTreasuryIT {
    @Autowired BusinessCalendar cal;
    @Autowired JdbcTemplate jdbc;

    @Test
    void weekendsAndHolidaysAreNotBusinessDays() {
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 11, 13), "EUR", "USD")).isTrue();   // 周五
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 11, 14), "EUR", "USD")).isFalse();  // 周六
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 12, 25), "USD", "KZT")).isFalse();  // USD 圣诞
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 3, 23), "EUR", "USD")).isTrue();    // 仅 KZT 假日
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 3, 23), "USD", "KZT")).isFalse();
    }

    @Test
    void wildcardHolidayAppliesToAllCurrencies() {
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 1, 1), "EUR")).isFalse();
    }

    @Test
    void contextStartsWithFlywayIncludingOutboxTable() {
        Integer n = jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_name in ('outbox_event','processed_event','deal','position')",
                Integer.class);
        assertThat(n).isEqualTo(4);
    }
}
