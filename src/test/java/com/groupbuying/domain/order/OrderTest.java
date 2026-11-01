package com.groupbuying.domain.order;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class OrderTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 21, 10, 5, 0);

    private Order newOrder(LocalDateTime createdAt) {
        return Order.builder().deliveryAddress("서울특별시 강남구 테헤란로 123 4층")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(createdAt).build();
    }

    @Test
    @DisplayName("생성 직후 상태는 ORDER_CREATED이다")
    void newOrder_isOrderCreated() {
        assertThat(newOrder(NOW).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
    }

    @Test
    @DisplayName("만료 시각은 생성 시각 + 5분이다")
    void expiresAt_isFiveMinutesAfterCreatedAt() {
        Order order = newOrder(NOW);

        assertThat(order.getCreatedAt()).isEqualTo(NOW);
        assertThat(order.getExpiresAt()).isEqualTo(LocalDateTime.of(2026, 8, 21, 10, 10, 0));
    }

    @Test
    @DisplayName("만료 시각은 생성 시각에 따라 달라지고, 자정을 넘겨도 계산된다")
    void expiresAt_followsCreatedAt_acrossMidnight() {
        Order order = newOrder(LocalDateTime.of(2026, 8, 21, 23, 58, 30));

        assertThat(order.getExpiresAt()).isEqualTo(LocalDateTime.of(2026, 8, 22, 0, 3, 30));
    }

    @Test
    @DisplayName("전달한 값(배송지, 수량, 단가, 총액)이 그대로 저장된다")
    void passedValues_arePreserved() {
        Order order = newOrder(NOW);

        assertThat(order.getDeliveryAddress()).isEqualTo("서울특별시 강남구 테헤란로 123 4층");
        assertThat(order.getQty()).isEqualTo(1);
        assertThat(order.getUnitPrice()).isEqualTo(99000);
        assertThat(order.getTotalAmount()).isEqualTo(99000);
        assertThat(order.getOid()).isNull();
    }
}
