package com.groupbuying.domain.groupbuying;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface GroupBuyingRepository extends JpaRepository<GroupBuying, Long> {
    boolean existsBySellerSidAndProductPidAndRound(Long sid, Long pid, int round);

    @Query(countQuery = "SELECT COUNT(gb) FROM GroupBuying gb",
            value =  "SELECT gb.gid FROM GroupBuying gb")
    Page<Long> findAllGid(Pageable pageable);

    @Query(countQuery =
            """
            SELECT COUNT(gb) FROM GroupBuying gb WHERE :now < gb.startAt and gb.qtySold < gb.qtyLimited
            """,
            value =
                    """
                    SELECT gb.gid FROM GroupBuying gb
                    WHERE :now < gb.startAt and gb.qtySold < gb.qtyLimited
                    """)
    Page<Long> findAllGidWithUpcoming(@Param("now") LocalDateTime now, Pageable pageable);

    @Query(countQuery =
            """
            SELECT COUNT(gb) FROM GroupBuying gb
            WHERE gb.startAt <= :now and :now < gb.endAt and gb.qtySold < gb.qtyLimited
            """,
            value =
                    """
                    SELECT gb.gid FROM GroupBuying gb
                    WHERE gb.startAt <= :now and :now < gb.endAt and gb.qtySold < gb.qtyLimited
                    """)
    Page<Long> findAllGidWithOngoing(@Param("now") LocalDateTime now, Pageable pageable);

    @Query(countQuery =
            """
            SELECT COUNT(gb) FROM GroupBuying gb
            WHERE :now < gb.endAt and gb.qtySold >= gb.qtyLimited
            """,
            value =
                    """
                    SELECT gb.gid FROM GroupBuying gb
                    WHERE :now < gb.endAt and gb.qtySold >= gb.qtyLimited
                    """)
    Page<Long> findAllGidWithSoldOut(@Param("now") LocalDateTime now, Pageable pageable);

    @Query(countQuery =
            """
            SELECT COUNT(gb) FROM GroupBuying gb
            WHERE gb.endAt <= :now
            """,
            value =
                    """
                    SELECT gb.gid FROM GroupBuying gb
                    WHERE gb.endAt <= :now
                    """)
    Page<Long> findAllGidWithEnded(@Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
        SELECT gb FROM GroupBuying gb JOIN FETCH gb.product JOIN FETCH gb.seller
        WHERE gb.gid IN :gids
        """)
    List<GroupBuying> findAllWithProductAndSellerByGidIn(@Param("gids") List<Long> gids);

    // 재고 차감(예약)
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE GroupBuying gb
            SET gb.qtySold = gb.qtySold + :qty WHERE gb.gid = :gid and gb.qtySold + :qty <= gb.qtyLimited
           """)
    int reserveStockIfAvailable(@Param("gid") Long gid, @Param("qty") int qty);

    // 재고 복구
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE GroupBuying gb
            SET gb.qtySold = gb.qtySold - :qty WHERE gb.gid = :gid and gb.qtySold >= :qty
           """)
    int releaseStockIfPossible(@Param("gid") Long gid, @Param("qty") int qty);

}
