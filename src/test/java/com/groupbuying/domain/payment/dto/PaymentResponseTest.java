package com.groupbuying.domain.payment.dto;

import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.payment.Payment;
import com.groupbuying.domain.payment.PaymentStatus;
import com.groupbuying.domain.payment.PgProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentResponseTest {

    private static final LocalDateTime T = LocalDateTime.of(2026, 8, 21, 10, 6, 10);

    private Payment payment() {
        Order order = Order.builder().deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000).createdAt(T).build();
        ReflectionTestUtils.setField(order, "oid", 10001L);
        Payment payment = Payment.builder().order(order).amount(99000).pgProvider(PgProvider.CACAO_PAY).requestedAt(T).build();
        ReflectionTestUtils.setField(payment, "paymentId", 5001L);
        return payment;
    }

    @Test
    @DisplayName("성공한 결제는 모든 필드가 그대로 옮겨진다")
    void from_success() {
        Payment payment = payment();
        payment.approve(9876543210123L, T.plusSeconds(2));

        PaymentResponse response = PaymentResponse.from(payment);

        assertThat(response.getPaymentId()).isEqualTo(5001L);
        assertThat(response.getOid()).isEqualTo(10001L);
        assertThat(response.getAmount()).isEqualTo(99000);
        assertThat(response.getPgProvider()).isEqualTo(PgProvider.CACAO_PAY);
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.getTxid()).isEqualTo(9876543210123L);
        assertThat(response.getRequestedAt()).isEqualTo(T);
        assertThat(response.getApprovedAt()).isEqualTo(T.plusSeconds(2));
    }

    @Test
    @DisplayName("실패한 결제는 txid·approvedAt이 null로 옮겨진다")
    void from_failed() {
        Payment payment = payment();
        payment.fail();

        PaymentResponse response = PaymentResponse.from(payment);

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(response.getTxid()).isNull();
        assertThat(response.getApprovedAt()).isNull();
    }

    @Test
    @DisplayName("JSON 키는 명세와 같다: paymentId, oid, amount, pgProvider, status, txid, requestedAt, approvedAt")
    void json_keys_matchSpec() throws Exception {
        Payment payment = payment();
        payment.approve(9876543210123L, T.plusSeconds(2));

        JsonNode node = JsonMapper.builder().build().readTree(JsonMapper.builder().build().writeValueAsString(PaymentResponse.from(payment)));

        assertThat(node.propertyNames()).containsExactlyInAnyOrder(
                "paymentId", "oid", "amount", "pgProvider", "status", "txid", "requestedAt", "approvedAt");
    }
}
