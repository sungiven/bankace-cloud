package com.bankace.treasury.infra.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankace.treasury.AbstractTreasuryIT;
import com.bankace.treasury.application.refdata.BusinessCalendarService;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class BusinessCalendarIT extends AbstractTreasuryIT {
    @Autowired BusinessCalendarService cal;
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
    void spotDateSkipsWeekendsAndHolidaysOfEitherCurrency() {
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 11, 11), 2, "EUR", "USD")).isEqualTo("2026-11-13");
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 11, 12), 2, "EUR", "USD")).isEqualTo("2026-11-16"); // 跨周末
        // 07-01(周三) +2：07-02 周四，07-03 USD 假日，07-04/05 周末 → 07-06
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 7, 1), 2, "EUR", "USD")).isEqualTo("2026-07-06");
        // 03-19(周四) +2：03-20 周五，03-23 KZT 假日（USD/KZT）→ 03-24；EUR/USD 则为 03-23
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 3, 19), 2, "USD", "KZT")).isEqualTo("2026-03-24");
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 3, 19), 2, "EUR", "USD")).isEqualTo("2026-03-23");
    }

    @Test
    void wildcardHolidayAppliesToAllCurrencies() {
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 1, 1), "EUR")).isFalse();
    }

    @Test
    void contextStartsWithFlywayWithoutOutboxTable() {
        Integer n = jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_schema = 'treasury' and table_name in ('processed_event','deal','position')",
                Integer.class);
        assertThat(n).isEqualTo(3);
        // outbox_event 只在微服务形态建（treasury-infra-kafka 提供迁移位置，见 OutboxBridgeIT）
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables where table_schema = 'treasury' "
                + "and table_name = 'outbox_event'", Integer.class)).isZero();
    }
}
