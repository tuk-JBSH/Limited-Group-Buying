package com.groupbuying.domain.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findByOrderOidAndStatus(Long oid, PaymentStatus status);

    @Query("""
            SELECT p FROM Payment p JOIN FETCH p.order o JOIN FETCH o.user
                        WHERE p.paymentId = :pid
            """)
    Optional<Payment> findWithOrderAndUserByPaymentId(@Param("pid") Long pid);

    boolean existsByOrderOidAndStatus(Long oid, PaymentStatus status);

    @Query("""
        SELECT DISTINCT p.order.oid FROM Payment p WHERE p.order.oid IN :oids
                AND p.status = com.groupbuying.domain.payment.PaymentStatus.PENDING
        """)
    List<Long> findAllOrderOidWithStatusInPending(@Param("oids") List<Long> oids);
}
