package com.groupbuying.domain.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {
    boolean existsByUserUidAndOrderStatusIn(Long uid, Collection<OrderStatus> statuses);

    // 조건은 사용자, 공동구매, 상태가 ORDER_CREATED 또는 PAYMENT_COMPLETED 중 하나. 반환은 Optional<Order>.
    @Query("""
            SELECT o FROM Order o WHERE o.user.uid = :uid AND o.groupBuying.gid = :gid
                        AND o.orderStatus IN :orderStatus
            """)
    Optional<Order> findActiveOrder(@Param("uid") Long uid, @Param("gid") Long gid,
                                    @Param("orderStatus") List<OrderStatus> orderStatus);

    @Query(countQuery = """
            SELECT COUNT(o) FROM Order o WHERE o.user.uid = :uid
            """,
            value = """
                    SELECT o FROM Order o JOIN FETCH o.groupBuying gb JOIN FETCH gb.product
                                WHERE o.user.uid = :uid
                    """
    )
    Page<Order> findMyOrders(@Param("uid") Long uid, Pageable pageable);

    @Query("""
            SELECT o FROM Order o JOIN FETCH o.groupBuying gb JOIN FETCH gb.product WHERE o.oid = :oid
            """)
    Optional<Order> findDetailById(@Param("oid") Long oid);

    @Query("""
            SELECT o FROM Order o JOIN FETCH o.groupBuying gb WHERE o.oid = :oid
            """)
    Optional<Order> findByOid(@Param("oid") Long oid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o FROM Order o WHERE o.oid = :oid
            """)
    Optional<Order> findByOidOnPessimisticLock(@Param("oid") Long oid);

    @Query("""
            SELECT o.oid FROM Order o WHERE o.orderStatus = :orderStatus
                        and o.expiresAt <= :now
            """)
    List<Long> findOidInExpiredOrders(@Param("orderStatus") OrderStatus orderStatus, @Param("now") LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o FROM Order o WHERE o.oid IN :oids ORDER BY o.oid
        """)
    List<Order> findAllByOids(@Param("oids") List<Long> oids);


}
