package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.refdata.Holiday;
import java.util.Collection;
import java.util.List;

/** 出站端口：节假日。 */
public interface HolidayRepository {
    /** currency 属于给定集合的全部节假日（调用方自行把 '*' 放进集合）。 */
    List<Holiday> findByCurrencyIn(Collection<String> currencies);
}
