package com.groupbuying.domain.order;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long oid;

    @Column(nullable = false)
    private Long gid;

    @Column(nullable = false)
    private Long uid;

    @Column(name = "delivery_address", nullable = false, length = 255)
    private String deliveryAddress;

    @Column(nullable = false)
    private Integer qty;

    @Column(name = "unit_price", nullable = false)
    private Integer unitPrice;

    @Column(name = "total_amount", nullable = false)
    private Integer totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_status", nullable = false, length = 30)
    private OrderStatus orderStatus;

    @Column(name = "order_date", nullable = false)
    private LocalDateTime orderDate;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Builder
    public Order(Long gid, Long uid, String deliveryAddress, Integer qty, Integer unitPrice, Integer totalAmount) {
        this.gid = gid;
        this.uid = uid;
        this.deliveryAddress = deliveryAddress;
        this.qty = qty;
        this.unitPrice = unitPrice;
        this.totalAmount = (totalAmount != null) ? totalAmount : (unitPrice * qty);
        this.orderStatus = OrderStatus.ORDER_CREATED;
        this.orderDate = LocalDateTime.now();
        this.createdAt = LocalDateTime.now();
        this.expiresAt = this.createdAt.plusMinutes(5); // 5분 유효시간
    }

    public void completePayment() {
        if (this.orderStatus == OrderStatus.CANCELLED) {
            throw new IllegalStateException("이미 취소된 주문은 결제 완료 처리할 수 없습니다.");
        }
        this.orderStatus = OrderStatus.PAYMENT_COMPLETED;
    }

    public void cancel() {
        if (this.orderStatus == OrderStatus.PAYMENT_COMPLETED) {
            throw new IllegalStateException("이미 결제 완료된 주문은 취소할 수 없습니다 (불변성 원칙).");
        }
        this.orderStatus = OrderStatus.CANCELLED;
    }

    public boolean isExpired(LocalDateTime now) {
        return now.isAfter(this.expiresAt);
    }
}
