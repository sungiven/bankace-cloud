package com.bankace.treasury.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalEntryRepository extends JpaRepository<JournalEntryEntity, Long> {
    List<JournalEntryEntity> findByDealNoOrderByLineNoAsc(String dealNo);
}
