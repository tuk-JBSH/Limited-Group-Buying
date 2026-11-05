package com.groupbuying.domain.payment;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 결제 상태 전이(PENDING → SUCCESS | FAILED)는 한 번만 일어나고, 이미 결과가 정해진 결제는 바뀌지 않는다.
class PaymentTest {

    private static final LocalDateTime REQUESTED = LocalDateTime.of(2026, 8, 21, 10, 6, 10);
    private static final LocalDateTime APPROVED = LocalDateTime.of(2026, 8, 21, 10, 6, 12);
    private static final Long TXID = 9876543210123L;

    private Payment newPayment() {
        return Payment.builder().amount(99000).pgProvider(PgProvider.LOSS_PAYMENTS).requestedAt(REQUESTED).build();
    }

    @Test
    @DisplayName("생성 직후에는 PENDING이고 txid·승인 시각이 없다")
    void newPayment_isPending() {
        Payment payment = newPayment();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getAmount()).isEqualTo(99000);
        assertThat(payment.getPgProvider()).isEqualTo(PgProvider.LOSS_PAYMENTS);
        assertThat(payment.getRequestedAt()).isEqualTo(REQUESTED);
        assertThat(payment.getTxid()).isNull();
        assertThat(payment.getApprovedAt()).isNull();
    }

    @Test
    @DisplayName("approve: PENDING이면 SUCCESS가 되고 txid와 전달한 승인 시각이 기록된다")
    void approve_fromPending_succeeds() {
        Payment payment = newPayment();

        payment.approve(TXID, APPROVED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getTxid()).isEqualTo(TXID);
        assertThat(payment.getApprovedAt()).isEqualTo(APPROVED);
        assertThat(payment.getRequestedAt()).isEqualTo(REQUESTED);
    }

    @Test
    @DisplayName("approve: 이미 SUCCESS면 IllegalStateException이고 최초 txid·승인 시각이 유지된다")
    void approve_twice_throwsAndKeepsFirstResult() {
        Payment payment = newPayment();
        payment.approve(TXID, APPROVED);

        assertThatThrownBy(() -> payment.approve(1L, APPROVED.plusMinutes(1))).isInstanceOf(IllegalStateException.class);

        assertThat(payment.getTxid()).isEqualTo(TXID);
        assertThat(payment.getApprovedAt()).isEqualTo(APPROVED);
    }

    @Test
    @DisplayName("approve: 이미 FAILED면 IllegalStateException이고 FAILED·txid 없음이 유지된다")
    void approve_afterFail_throwsAndStaysFailed() {
        Payment payment = newPayment();
        payment.fail();

        assertThatThrownBy(() -> payment.approve(TXID, APPROVED)).isInstanceOf(IllegalStateException.class);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getTxid()).isNull();
        assertThat(payment.getApprovedAt()).isNull();
    }

    @Test
    @DisplayName("fail: PENDING이면 FAILED가 되고 txid·승인 시각은 비어 있다")
    void fail_fromPending_fails() {
        Payment payment = newPayment();

        payment.fail();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getTxid()).isNull();
        assertThat(payment.getApprovedAt()).isNull();
    }

    @Test
    @DisplayName("fail: 이미 SUCCESS면 IllegalStateException이고 SUCCESS가 유지된다 (승인된 결제를 실패로 되돌리지 않음)")
    void fail_afterSuccess_throwsAndStaysSuccess() {
        Payment payment = newPayment();
        payment.approve(TXID, APPROVED);

        assertThatThrownBy(payment::fail).isInstanceOf(IllegalStateException.class);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getTxid()).isEqualTo(TXID);
    }

    @Test
    @DisplayName("fail: 이미 FAILED면 IllegalStateException")
    void fail_twice_throws() {
        Payment payment = newPayment();
        payment.fail();

        assertThatThrownBy(payment::fail).isInstanceOf(IllegalStateException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
    }
}
