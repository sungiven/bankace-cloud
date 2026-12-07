package com.bankace.treasury.infra.refdata;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** 营业日历：周末，或任一给定币种（及 '*' 全币种）假日，均非营业日。 */
@Component
public class BusinessCalendar {
    private final HolidayRepository holidays;

    public BusinessCalendar(HolidayRepository holidays) {
        this.holidays = holidays;
    }

    public boolean isBusinessDay(LocalDate d, String... currencies) {
        DayOfWeek dow = d.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return false;
        }
        List<String> keys = new ArrayList<>(List.of(currencies));
        keys.add("*");
        return !holidays.existsByHolidayDateAndCurrencyIn(d, keys);
    }

    /** 自 from 起向后数 n 个共同营业日（对所有给定币种及 '*' 均为营业日）。即期起息日 = addBusinessDays(业务日, 2, base, term)。 */
    public LocalDate addBusinessDays(LocalDate from, int n, String... currencies) {
        LocalDate d = from;
        int counted = 0;
        while (counted < n) {
            d = d.plusDays(1);
            if (isBusinessDay(d, currencies)) {
                counted++;
            }
        }
        return d;
    }
}
