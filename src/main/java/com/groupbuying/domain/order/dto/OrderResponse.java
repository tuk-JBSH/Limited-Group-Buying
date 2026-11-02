package com.groupbuying.domain.order.dto;

import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderStatus;
import lombok.Getter;

import java.time.LocalDateTime;

/*
    명세 (§4.1 요청·응답과 서비스 확인 순서 ②)

    요청 본문: gid, qty, deliveryAddress
    응답(201 또는 200): oid, gid, deliveryAddress, qty, unitPrice, totalAmount,
    orderStatus, createdAt, expiresAt (uid는 싣지 않음)
    ② 같은 사용자의 같은 공동구매에 진행 중(ORDER_CREATED 또는 PAYMENT_COMPLETED)인 주문이 있으면 기존 주문을 그대로 반환
 */

@Getter
public class OrderResponse {
    private final Long oid;
    private final Long gid;
    private final String deliveryAddress;
    private final int qty;
    private final int unitPrice;
    private final int totalAmount;
    private final OrderStatus orderStatus;
    private final LocalDateTime createdAt;
    private final LocalDateTime expiresAt;

    private OrderResponse(Long oid, Long gid, String deliveryAddress, int qty, int unitPrice, int totalAmount,
                         OrderStatus orderStatus, LocalDateTime createdAt, LocalDateTime expiresAt) {
        this.oid = oid;
        this.gid = gid;
        this.deliveryAddress = deliveryAddress;
        this.qty = qty;
        this.unitPrice = unitPrice;
        this.totalAmount = totalAmount;
        this.orderStatus = orderStatus;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public static OrderResponse from(Order order) {
        return new OrderResponse(order.getOid(), order.getGroupBuying().getGid(), order.getDeliveryAddress(),
                order.getQty(), order.getUnitPrice(), order.getTotalAmount(), order.getOrderStatus(),
                order.getCreatedAt(), order.getExpiresAt());
    }
}
