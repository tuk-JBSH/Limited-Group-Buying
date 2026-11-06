package com.groupbuying.domain.payment.gateway;

import com.groupbuying.domain.payment.PgProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
}
