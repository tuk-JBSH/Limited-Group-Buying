package com.groupbuying.domain.payment.gateway;

import com.groupbuying.domain.payment.PgProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FakePaymentGatewayTest {

    private final PaymentGateway gateway = new FakePaymentGateway();

    @Test
    @DisplayName("승인하면 13자리 양수 txid를 발급하고, 호출마다 값이 달라진다")
    void approve_issuesThirteenDigitTxid() {
        Set<Long> issued = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            Long txid = gateway.approvePayment(PgProvider.LOSS_PAYMENTS, 99000);
            assertThat(txid).isBetween(1_000_000_000_000L, 9_999_999_999_999L);
            issued.add(txid);
        }
        assertThat(issued.size()).isGreaterThan(90);
    }

    @Test
    @DisplayName("지연 설정이 없으면(기본 0) 바로 응답하고, 설정하면 그만큼 기다린 뒤 응답한다")
    void latency_isConfigurable() {
        PaymentGateway fast = new FakePaymentGateway();
        long start = System.nanoTime();
        fast.approvePayment(PgProvider.LOSS_PAYMENTS, 99000);
        assertThat((System.nanoTime() - start) / 1_000_000).isLessThan(50);

        FakePaymentGateway slow = new FakePaymentGateway();
        ReflectionTestUtils.setField(slow, "latencyMs", 120L);
        start = System.nanoTime();
        slow.approvePayment(PgProvider.LOSS_PAYMENTS, 99000);
        assertThat((System.nanoTime() - start) / 1_000_000).isGreaterThanOrEqualTo(110);
    }
}
