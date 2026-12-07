package com.bankace.treasury.infra.trading;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DealRepository extends JpaRepository<DealEntity, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DealEntity d where d.dealNo = :dealNo")
    Optional<DealEntity> findForUpdate(@Param("dealNo") String dealNo);

    List<DealEntity> findByStatus(DealStatus status, Pageable p);

    @Query("select d from DealEntity d")
    List<DealEntity> findPage(Pageable p);
}
