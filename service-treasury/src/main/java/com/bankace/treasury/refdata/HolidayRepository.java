package com.bankace.treasury.refdata;

import java.time.LocalDate;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayRepository extends JpaRepository<Holiday, Holiday.Key> {
    boolean existsByHolidayDateAndCurrencyIn(LocalDate holidayDate, Collection<String> currencies);
}
