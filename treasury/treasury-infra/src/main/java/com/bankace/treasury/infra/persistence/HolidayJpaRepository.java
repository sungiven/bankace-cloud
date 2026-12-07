package com.bankace.treasury.infra.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface HolidayJpaRepository extends JpaRepository<HolidayEntity, HolidayEntity.Key> {
    List<HolidayEntity> findByCurrencyIn(Collection<String> currencies);
}
