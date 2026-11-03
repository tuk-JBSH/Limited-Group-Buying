package com.groupbuying.domain.order.dto;

/*
    POST /api/v1/orders/{oid}/cancel. JWT 필요. 본인 주문만 취소할 수 있다
    (타인 주문 403 FORBIDDEN_ACCESS, 없는 oid 404 RESOURCE_NOT_FOUND).
    ORDER_CREATED만 취소할 수 있으며 PAYMENT_COMPLETED·CANCELLED는 409 ALREADY_PROCESSED_ORDER.
    취소하면 상태를 CANCELLED로 바꾸고 cancelled_at을 저장하며,
    같은 트랜잭션에서 공동구매의 qty_sold를 주문 수량만큼 되돌린다(재고 복구).
    응답 200 OK의 data: oid, orderStatus: "CANCELLED", cancelledAt.
 */

import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderStatus;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
public class OrderCancelResponse {
    private final Long oid;
    private final OrderStatus orderStatus;
    private final LocalDateTime cancelledAt;

    private OrderCancelResponse(Long oid, OrderStatus orderStatus, LocalDateTime cancelledAt) {
        this.oid = oid;
        this.orderStatus = orderStatus;
        this.cancelledAt = cancelledAt;
    }

    public static OrderCancelResponse from(Order order) {
        return new OrderCancelResponse(order.getOid(), order.getOrderStatus(), order.getCancelledAt());
    }
}
