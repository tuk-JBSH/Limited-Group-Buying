package com.groupbuying.domain.groupbuying;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface GroupBuyingRepository extends JpaRepository<GroupBuying, Long> {
    boolean existsBySellerSidAndProductPidAndRound(Long sid, Long pid, int round);

    @Query(countQuery = "SELECT COUNT(gb) FROM GroupBuying gb",
            value =  "SELECT gb FROM GroupBuying gb join fetch gb.product join fetch gb.seller")
    Page<GroupBuying> findAllWithProductAndSeller(Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT gb FROM GroupBuying gb WHERE gb.gid=:gid")
    Optional<GroupBuying> findByIdOnPessimisticLock(@Param("gid") Long gid);

    @Query(countQuery =
            """
            SELECT COUNT(gb) FROM GroupBuying gb WHERE :now < gb.startAt and gb.qtySold < gb.qtyLimited
            """,
            value =
            """
            SELECT gb FROM GroupBuying gb join fetch gb.product join fetch gb.seller
            WHERE :now < gb.startAt and gb.qtySold < gb.qtyLimited
            """)
    Page<GroupBuying> findAllWithUpcoming(@Param("now") LocalDateTime now, Pageable pageable);

    @Query(countQuery =
            """
            SELECT COUNT(gb) FROM GroupBuying gb
            WHERE gb.startAt <= :now and :now < gb.endAt and gb.qtySold < gb.qtyLimited
            """,
            value =
                    """
                    SELECT gb FROM GroupBuying gb join fetch gb.product join fetch gb.seller
                    WHERE gb.startAt <= :now and :now < gb.endAt and gb.qtySold < gb.qtyLimited
                    """)
    Page<GroupBuying> findAllWithOngoing(@Param("now") LocalDateTime now, Pageable pageable);

    @Query(countQuery =
            """
            SELECT COUNT(gb) FROM GroupBuying gb
            WHERE :now < gb.endAt and gb.qtySold >= gb.qtyLimited
            """,
            value =
                    """
                    SELECT gb FROM GroupBuying gb join fetch gb.product join fetch gb.seller
                    WHERE :now < gb.endAt and gb.qtySold >= gb.qtyLimited
                    """)
    Page<GroupBuying> findAllWithSoldOut(@Param("now") LocalDateTime now, Pageable pageable);

    @Query(countQuery =
            """
            SELECT COUNT(gb) FROM GroupBuying gb
            WHERE gb.endAt <= :now
            """,
            value =
                    """
                    SELECT gb FROM GroupBuying gb join fetch gb.product join fetch gb.seller
                    WHERE gb.endAt <= :now
                    """)
    Page<GroupBuying> findAllWithEnded(@Param("now") LocalDateTime now, Pageable pageable);
}
