package com.groupbuying.domain.groupbuying;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface GroupBuyingRepository extends JpaRepository<GroupBuying, Long> {

    Page<GroupBuying> findByStatus(GroupBuyingStatus status, Pageable pageable);

    /**
     * STEP 1 (Baseline): 비관적 락(PESSIMISTIC_WRITE / SELECT ... FOR UPDATE)을 이용한 조회
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM GroupBuying g WHERE g.gid = :gid")
    Optional<GroupBuying> findByIdWithPessimisticLock(@Param("gid") Long gid);
}
