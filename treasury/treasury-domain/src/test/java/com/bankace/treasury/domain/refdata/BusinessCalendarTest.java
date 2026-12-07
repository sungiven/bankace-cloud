package com.bankace.treasury.domain.refdata;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 营业日历纯单测；节假日取自 V3 种子数据（与 BusinessCalendarIT 用例一致）。 */
class BusinessCalendarTest {
    static final List<Holiday> SEED = List.of(
            new Holiday(LocalDate.of(2026, 1, 1), "*", "元旦"),
            new Holiday(LocalDate.of(2026, 3, 21), "KZT", "Nauryz"),
            new Holiday(LocalDate.of(2026, 3, 22), "KZT", "Nauryz"),
            new Holiday(LocalDate.of(2026, 3, 23), "KZT", "Nauryz"),
            new Holiday(LocalDate.of(2026, 5, 1), "KZT", "劳动节"),
            new Holiday(LocalDate.of(2026, 7, 3), "USD", "美国独立日(observed)"),
            new Holiday(LocalDate.of(2026, 12, 25), "USD", "圣诞"),
            new Holiday(LocalDate.of(2026, 12, 25), "EUR", "圣诞"),
            new Holiday(LocalDate.of(2026, 12, 25), "GBP", "圣诞"));

    final BusinessCalendar cal = new BusinessCalendar(SEED);

    @Test
    void weekendsAndHolidaysAreNotBusinessDays() {
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 11, 13), "EUR", "USD")).isTrue();   // 周五
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 11, 14), "EUR", "USD")).isFalse();  // 周六
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 11, 15), "EUR", "USD")).isFalse();  // 周日
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 12, 25), "USD", "KZT")).isFalse();  // USD 圣诞
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 3, 23), "EUR", "USD")).isTrue();    // 仅 KZT 假日
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 3, 23), "USD", "KZT")).isFalse();
    }

    @Test
    void spotDateSkipsWeekendsAndHolidaysOfEitherCurrency() {
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 11, 11), 2, "EUR", "USD")).isEqualTo("2026-11-13");
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 11, 12), 2, "EUR", "USD")).isEqualTo("2026-11-16"); // 跨周末
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 7, 1), 2, "EUR", "USD")).isEqualTo("2026-07-06");
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 3, 19), 2, "USD", "KZT")).isEqualTo("2026-03-24");
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 3, 19), 2, "EUR", "USD")).isEqualTo("2026-03-23");
    }

    @Test
    void wildcardHolidayAppliesToAllCurrencies() {
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 1, 1), "EUR")).isFalse();
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 1, 1))).isFalse();
    }

    @Test
    void holidaysOfOtherCurrenciesAreIgnoredAndZeroDaysIsIdentity() {
        assertThat(cal.isBusinessDay(LocalDate.of(2026, 7, 3), "EUR", "GBP")).isTrue();
        assertThat(cal.addBusinessDays(LocalDate.of(2026, 11, 14), 0, "EUR", "USD")).isEqualTo("2026-11-14");
        assertThat(new BusinessCalendar(List.of()).isBusinessDay(LocalDate.of(2026, 12, 25), "USD")).isTrue();
    }
}
