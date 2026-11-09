package com.groupbuying.domain.order;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    @DisplayName("생성 직후에는 취소 시각이 없다")
    void newOrder_hasNoCancelledAt() {
        assertThat(newOrder(NOW).getCancelledAt()).isNull();
    }

    @Test
    @DisplayName("cancelOrder: ORDER_CREATED 주문은 CANCELLED가 되고 전달한 시각이 취소 시각으로 기록된다")
    void cancelOrder_fromOrderCreated_cancels() {
        Order order = newOrder(NOW);
        LocalDateTime cancelAt = NOW.plusMinutes(2);

        order.cancelOrder(cancelAt);

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelledAt()).isEqualTo(cancelAt);
    }

    @Test
    @DisplayName("cancelOrder: 취소해도 생성·만료 시각은 바뀌지 않는다")
    void cancelOrder_keepsCreatedAndExpiresAt() {
        Order order = newOrder(NOW);

        order.cancelOrder(NOW.plusMinutes(1));

        assertThat(order.getCreatedAt()).isEqualTo(NOW);
        assertThat(order.getExpiresAt()).isEqualTo(NOW.plusMinutes(5));
    }

    @Test
    @DisplayName("cancelOrder: 이미 CANCELLED면 ALREADY_PROCESSED_ORDER이고 최초 취소 시각이 유지된다")
    void cancelOrder_alreadyCancelled_throwsAndKeepsFirstCancelledAt() {
        Order order = newOrder(NOW);
        order.cancelOrder(NOW.plusMinutes(1));

        assertThatThrownBy(() -> order.cancelOrder(NOW.plusMinutes(4))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelledAt()).isEqualTo(NOW.plusMinutes(1));
    }

    @Test
    @DisplayName("cancelOrder: PAYMENT_COMPLETED는 취소할 수 없고 상태와 취소 시각이 변하지 않는다 (상태 불변성)")
    void cancelOrder_paymentCompleted_throwsAndUnchanged() {
        Order order = newOrder(NOW);
        ReflectionTestUtils.setField(order, "orderStatus", OrderStatus.PAYMENT_COMPLETED);

        assertThatThrownBy(() -> order.cancelOrder(NOW.plusMinutes(1))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(order.getCancelledAt()).isNull();
    }

    @Test
    @DisplayName("completePayment: ORDER_CREATED 주문은 PAYMENT_COMPLETED가 되고 취소 시각은 없다")
    void completePayment_fromOrderCreated_completes() {
        Order order = newOrder(NOW);

        order.completePayment();

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(order.getCancelledAt()).isNull();
    }

    @Test
    @DisplayName("completePayment: 이미 CANCELLED면 ALREADY_PROCESSED_ORDER이고 취소 상태가 유지된다")
    void completePayment_whenCancelled_throws() {
        Order order = newOrder(NOW);
        order.cancelOrder(NOW.plusMinutes(1));

        assertThatThrownBy(order::completePayment).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    @DisplayName("completePayment: 이미 PAYMENT_COMPLETED면 ALREADY_PROCESSED_ORDER (중복 확정 방지)")
    void completePayment_twice_throws() {
        Order order = newOrder(NOW);
        order.completePayment();

        assertThatThrownBy(order::completePayment).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);
    }

    @Test
    @DisplayName("상태 불변성(Rule-ORD-03): 결제 완료된 주문은 취소로 되돌릴 수 없다")
    void cancelOrder_afterPaymentCompleted_throwsAndStaysCompleted() {
        Order order = newOrder(NOW);
        order.completePayment();

        assertThatThrownBy(() -> order.cancelOrder(NOW.plusMinutes(1))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(order.getCancelledAt()).isNull();
    }
}
