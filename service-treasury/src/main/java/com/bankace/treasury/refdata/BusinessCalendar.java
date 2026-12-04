package com.bankace.treasury.refdata;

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
}
