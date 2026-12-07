package com.bankace.treasury.application.refdata;

import com.bankace.treasury.application.port.HolidayRepository;
import com.bankace.treasury.domain.refdata.BusinessCalendar;
import com.bankace.treasury.domain.refdata.Holiday;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** 营业日历：每次调用按给定币种（及 '*'）从仓储读取当前节假日，构造领域日历计算（不缓存）。 */
@Service
public class BusinessCalendarService {
    private final HolidayRepository holidays;

    public BusinessCalendarService(HolidayRepository holidays) {
        this.holidays = holidays;
    }

    /** 覆盖给定币种及 '*' 全币种节假日的日历。 */
    public BusinessCalendar calendarFor(String... currencies) {
        List<String> keys = new ArrayList<>(List.of(currencies));
        keys.add(Holiday.ALL_CURRENCIES);
        return new BusinessCalendar(holidays.findByCurrencyIn(keys));
    }

    public boolean isBusinessDay(LocalDate d, String... currencies) {
        return calendarFor(currencies).isBusinessDay(d, currencies);
    }

    /** 自 from 起向后数 n 个共同营业日。即期起息日 = addBusinessDays(业务日, 2, base, term)。 */
    public LocalDate addBusinessDays(LocalDate from, int n, String... currencies) {
        return calendarFor(currencies).addBusinessDays(from, n, currencies);
    }
}
