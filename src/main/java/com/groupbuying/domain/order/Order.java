package com.groupbuying.domain.order;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "orders")
public class Order {
    private static final int EXPIRE_MAX = 5;

    @Getter
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long oid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(nullable = false, name = "gid")
    @Getter
    private GroupBuying groupBuying;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(nullable = false, name = "uid")
    @Getter
    private User user;

    @Getter
    @Column(nullable = false, length = 255)
    private String deliveryAddress;

    @Getter
    @Column(nullable = false)
    private int qty;

    @Getter
    @Column(nullable = false)
    private int unitPrice;

    @Getter
    @Column(nullable = false)
    private int totalAmount;

    @Getter
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus orderStatus;

    @Getter
    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Getter
    @Column(nullable = false)
    private LocalDateTime expiresAt;

    @Getter
    @Column
    private LocalDateTime cancelledAt;

    @Builder
    private Order(GroupBuying groupBuying, User user, String deliveryAddress,
                  int qty, int unitPrice, int totalAmount, LocalDateTime createdAt) {
        this.groupBuying = groupBuying;
        this.user = user;
        this.deliveryAddress = deliveryAddress;
        this.qty = qty;
        this.unitPrice = unitPrice;
        this.totalAmount = totalAmount;
        this.orderStatus = OrderStatus.ORDER_CREATED;
        this.createdAt = createdAt;
        this.expiresAt = createdAt.plusMinutes(EXPIRE_MAX);
    }

    public void cancelOrder(LocalDateTime now) {
        if (orderStatus != OrderStatus.ORDER_CREATED) {
            throw new BusinessException(ErrorCode.ALREADY_PROCESSED_ORDER);
        }

        orderStatus = OrderStatus.CANCELLED;
        cancelledAt = now;
    }

    public void completePayment(){
        if(orderStatus != OrderStatus.ORDER_CREATED){
            throw new BusinessException(ErrorCode.ALREADY_PROCESSED_ORDER);
        }
        orderStatus =  OrderStatus.PAYMENT_COMPLETED;

    }
}
