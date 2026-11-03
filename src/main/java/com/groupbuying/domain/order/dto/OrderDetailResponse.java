package com.groupbuying.domain.order.dto;

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.product.Product;
import lombok.Getter;

import java.time.LocalDateTime;

/*
    §4.4 GET /api/v1/orders/{oid}: 단건 주문의 상세 정보를 조회합니다.
    현재 구현 범위(확정): 본인 주문만 조회할 수 있다.
    다른 사용자의 주문이면 403 FORBIDDEN_ACCESS, 없는 oid면 404 RESOURCE_NOT_FOUND.
    관리자 접근은 ADMIN 역할 도입 시 추가한다.
    응답 200 OK의 data: oid, gid, product{pid, name},
    deliveryAddress, qty, totalAmount, orderStatus, createdAt, expiresAt.
 */

@Getter
public class OrderDetailResponse {
    private final Long oid;
    private final Long gid;
    private final ProductSummary product;
    private final String deliveryAddress;
    private final int qty;
    private final int totalAmount;
    private final OrderStatus orderStatus;
    private final LocalDateTime createdAt;
    private final LocalDateTime expiresAt;

    private OrderDetailResponse(Long oid, Long gid, ProductSummary product, String deliveryAddress,
                                int qty, int totalAmount, OrderStatus orderStatus,
                                LocalDateTime createdAt, LocalDateTime expiresAt) {
        this.oid = oid;
        this.gid = gid;
        this.product = product;
        this.deliveryAddress = deliveryAddress;
        this.qty = qty;
        this.totalAmount = totalAmount;
        this.orderStatus = orderStatus;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    @Getter
    public static class ProductSummary{
        private final Long pid;
        private final String name;

        private ProductSummary(Long pid, String name) {
            this.pid = pid;
            this.name = name;
        }
    }

    public static OrderDetailResponse from(Order order) {
        GroupBuying groupBuying = order.getGroupBuying();
        Product pd = groupBuying.getProduct();
        ProductSummary product =
                new ProductSummary(pd.getPid(), pd.getName());

        return new OrderDetailResponse(order.getOid(), groupBuying.getGid(), product,
                order.getDeliveryAddress(), order.getQty(), order.getTotalAmount(),
                order.getOrderStatus(), order.getCreatedAt(), order.getExpiresAt());
    }
}
