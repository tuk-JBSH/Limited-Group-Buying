package com.groupbuying.domain.order;

import com.groupbuying.domain.order.dto.OrderResponse;
import lombok.Getter;

@Getter
public class OrderResult {
    private final OrderResponse orderResponse;
    private final boolean created;

    private OrderResult(OrderResponse orderResponse, boolean created) {
        this.orderResponse = orderResponse;
        this.created = created;
    }

    public static OrderResult existing(OrderResponse orderResponse) {
        return new OrderResult(orderResponse, false);
    }

    public static OrderResult created(OrderResponse orderResponse) {
        return new OrderResult(orderResponse, true);
    }
}
