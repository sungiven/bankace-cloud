package com.bankace.treasury.domain.refdata;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 营业日历：周末，或任一给定币种（及 '*' 全币种）假日，均非营业日。
 * 纯对象：节假日由调用方（应用层经仓储端口）一次性传入。
 */
public final class BusinessCalendar {
    private final Map<String, Set<LocalDate>> holidaysByCurrency = new HashMap<>();

    public BusinessCalendar(Collection<Holiday> holidays) {
        for (Holiday h : holidays) {
            holidaysByCurrency.computeIfAbsent(h.currency(), k -> new HashSet<>()).add(h.date());
        }
    }

    public boolean isBusinessDay(LocalDate d, String... currencies) {
        DayOfWeek dow = d.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return false;
        }
        if (isHoliday(d, Holiday.ALL_CURRENCIES)) {
            return false;
        }
        for (String ccy : currencies) {
            if (isHoliday(d, ccy)) {
                return false;
            }
        }
        return true;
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

    private boolean isHoliday(LocalDate d, String currency) {
        Set<LocalDate> days = holidaysByCurrency.get(currency);
        return days != null && days.contains(d);
    }
}
