package com.groupbuying.domain.payment;

import com.groupbuying.domain.order.Order;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Getter
public class Payment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long paymentId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(nullable = false, name = "oid")
    private Order order;
    private int amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PgProvider pgProvider;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    private Long txid;

    @Column(nullable = false)
    private LocalDateTime requestedAt;
    private LocalDateTime approvedAt;

    @Builder
    private Payment(Order order, int amount, LocalDateTime requestedAt, PgProvider pgProvider) {
        this.order = order;
        this.amount = amount;
        this.requestedAt = requestedAt;
        this.pgProvider = pgProvider;
        this.status = PaymentStatus.PENDING;
    }

    public void approve(Long txid, LocalDateTime now){
        if(status != PaymentStatus.PENDING){
            throw new IllegalStateException();
        }
        status = PaymentStatus.SUCCESS;
        this.txid = txid;
        approvedAt = now;

    }

    public void fail(){
        if(status != PaymentStatus.PENDING){
            throw new IllegalStateException();
        }
        status = PaymentStatus.FAILED;

    }
}
