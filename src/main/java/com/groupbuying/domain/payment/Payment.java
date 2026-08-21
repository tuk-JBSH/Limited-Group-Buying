package com.groupbuying.domain.payment;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long paymentId;

    @Column(nullable = false)
    private Long oid;

    @Column(nullable = false)
    private Integer amount;

    @Column(nullable = false, length = 50)
    private String pg;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(nullable = false)
    private Long txid;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Builder
    public Payment(Long oid, Integer amount, String pg, Long txid, PaymentStatus status) {
        this.oid = oid;
        this.amount = amount;
        this.pg = pg;
        this.txid = txid;
        this.status = (status != null) ? status : PaymentStatus.PENDING;
        this.requestedAt = LocalDateTime.now();
    }

    public void approve(LocalDateTime approvedAt) {
        this.status = PaymentStatus.SUCCESS;
        this.approvedAt = approvedAt;
    }

    public void fail() {
        this.status = PaymentStatus.FAILED;
    }
}
