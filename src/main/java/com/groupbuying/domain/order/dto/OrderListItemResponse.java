package com.groupbuying.domain.order.dto;

import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderStatus;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
public class OrderListItemResponse {
    private final Long oid;
    private final Long gid;
    private final String productName;
    private final int qty;
    private final int totalAmount;
    private final OrderStatus orderStatus;

    private final LocalDateTime createdAt;
    private final LocalDateTime expiresAt;

    private OrderListItemResponse(Long oid, Long gid, String productName, int qty, int totalAmount,
                                 OrderStatus orderStatus, LocalDateTime createdAt, LocalDateTime expiresAt) {
        this.oid = oid;
        this.gid = gid;
        this.productName = productName;
        this.qty = qty;
        this.totalAmount = totalAmount;
        this.orderStatus = orderStatus;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public static OrderListItemResponse from(Order order) {
        return new OrderListItemResponse(order.getOid(), order.getGroupBuying().getGid(),
                order.getGroupBuying().getProduct().getName(), order.getQty(), order.getTotalAmount(), order.getOrderStatus(),
                order.getCreatedAt(), order.getExpiresAt());
    }

}
