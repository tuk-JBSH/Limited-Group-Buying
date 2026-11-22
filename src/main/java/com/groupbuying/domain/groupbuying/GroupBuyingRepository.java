package com.groupbuying.domain.groupbuying;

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

    boolean existsBySellerUserUidAndEndAtAfter(Long uid, LocalDateTime now);

    @Query("SELECT gb.gid FROM GroupBuying gb")
    List<Long> findAllGid(Pageable pageable);

    @Query("SELECT COUNT(gb) FROM GroupBuying gb")
    long findAllGidCount();

    @Query("""
            SELECT gb.gid FROM GroupBuying gb
            WHERE gb.startAt < :cursorAt OR (gb.startAt = :cursorAt AND gb.gid < :cursorGid)
            ORDER BY gb.startAt DESC, gb.gid DESC
            """)
    List<Long> findAllGidAfter(@Param("cursorAt") LocalDateTime cursorAt,
                               @Param("cursorGid") Long cursorGid, Pageable pageable);

    @Query("""
            SELECT gb.gid FROM GroupBuying gb
            WHERE gb.soldOut = false and :now < gb.startAt
            """)
    List<Long> findAllGidWithUpcoming(@Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            SELECT gb.gid FROM GroupBuying gb
            WHERE (gb.startAt < :cursorAt OR (gb.startAt = :cursorAt AND gb.gid < :cursorGid))
            AND gb.soldOut = false and :now < gb.startAt
            ORDER BY gb.startAt DESC, gb.gid DESC
            """)
    List<Long> findAllGidWithUpcomingAfter(@Param("cursorAt") LocalDateTime cursorAt,
                                           @Param("cursorGid") Long cursorGid,
                                           @Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            SELECT COUNT(gb) FROM GroupBuying gb WHERE gb.soldOut = false and :now < gb.startAt
            """)
    long findAllGidWithUpcomingCount(@Param("now") LocalDateTime now);

    @Query("""
            SELECT gb.gid FROM GroupBuying gb
            WHERE gb.soldOut = false and gb.startAt <= :now and :now < gb.endAt
            """)
    List<Long> findAllGidWithOngoing(@Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            SELECT gb.gid FROM GroupBuying gb
            WHERE (gb.startAt < :cursorAt OR (gb.startAt = :cursorAt AND gb.gid < :cursorGid))
            AND gb.soldOut = false and gb.startAt <= :now and :now < gb.endAt
            ORDER BY gb.startAt DESC, gb.gid DESC
            """)
    List<Long> findAllGidWithOngoingAfter(@Param("cursorAt") LocalDateTime cursorAt,
                                          @Param("cursorGid") Long cursorGid,
                                          @Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            SELECT COUNT(gb) FROM GroupBuying gb
            WHERE gb.soldOut = false and gb.startAt <= :now and :now < gb.endAt
            """)
    long findAllGidWithOngoingCount(@Param("now") LocalDateTime now);

    @Query("""
            SELECT gb.gid FROM GroupBuying gb
            WHERE gb.soldOut = true and :now < gb.endAt
            """)
    List<Long> findAllGidWithSoldOut(@Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            SELECT gb.gid FROM GroupBuying gb
            WHERE (gb.startAt < :cursorAt OR (gb.startAt = :cursorAt AND gb.gid < :cursorGid))
            AND gb.soldOut = true and :now < gb.endAt
            ORDER BY gb.startAt DESC, gb.gid DESC
            """)
    List<Long> findAllGidWithSoldOutAfter(@Param("cursorAt") LocalDateTime cursorAt,
                                          @Param("cursorGid") Long cursorGid,
                                          @Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            SELECT COUNT(gb) FROM GroupBuying gb
            WHERE gb.soldOut = true and :now < gb.endAt
            """)
    long findAllGidWithSoldOutCount(@Param("now") LocalDateTime now);

    @Query("""
            SELECT gb.gid FROM GroupBuying gb WHERE gb.endAt <= :now
            """)
    List<Long> findAllGidWithEnded(@Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            SELECT gb.gid FROM GroupBuying gb
            WHERE (gb.endAt < :cursorAt OR (gb.endAt = :cursorAt AND gb.gid < :cursorGid))
            AND gb.endAt <= :now
            ORDER BY gb.endAt DESC, gb.gid DESC
            """)
    List<Long> findAllGidWithEndedAfter(@Param("cursorAt") LocalDateTime cursorAt,
                                        @Param("cursorGid") Long cursorGid,
                                        @Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            SELECT COUNT(gb) FROM GroupBuying gb WHERE gb.endAt <= :now
            """)
    long findAllGidWithEndedCount(@Param("now") LocalDateTime now);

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
