package com.bankace.treasury.infra.clearing;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MtMessageRepository extends JpaRepository<MtMessageEntity, String> {
    List<MtMessageEntity> findByDealNoOrderByCreatedAtAsc(String dealNo);

    List<MtMessageEntity> findByDealNo(String dealNo, Pageable p);
}
