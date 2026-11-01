package com.groupbuying.domain.order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {
    // 조건은 사용자, 공동구매, 상태가 ORDER_CREATED 또는 PAYMENT_COMPLETED 중 하나. 반환은 Optional<Order>.
    @Query("""
            SELECT o FROM Order o WHERE o.user.uid = :uid AND o.groupBuying.gid = :gid
                        AND o.orderStatus IN :orderStatus
            """)
    Optional<Order> findActiveOrder(@Param("uid") Long uid, @Param("gid") Long gid,
                                    @Param("orderStatus") List<OrderStatus> orderStatus);
}
