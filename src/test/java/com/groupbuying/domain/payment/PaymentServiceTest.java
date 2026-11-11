package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.exception.PgServiceUnavailableException;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.payment.dto.PaymentRequest;
import com.groupbuying.domain.payment.dto.PaymentResponse;
import com.groupbuying.domain.payment.gateway.PaymentGateway;
import com.groupbuying.domain.user.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// 결제 요청의 조율: begin → (트랜잭션 밖) PG 호출 → complete 또는 fail. 각 단계의 규칙은 PaymentTransactionServiceTest가 검증한다.
@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final Long UID = 1L;
    private static final Long OID = 10001L;
    private static final Long PAYMENT_ID = 5001L;
    private static final Long TXID = 9876543210123L;

    @Mock
    private PaymentGateway paymentGateway;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentTransactionService paymentTransactionService;
    @InjectMocks
    private PaymentService paymentService;

    private Payment payment(long ownerUid, PaymentStatus status) {
        User owner = User.builder().email("o@abc.com").password("hashed").name("주문자").build();
        ReflectionTestUtils.setField(owner, "uid", ownerUid);
        GroupBuying groupBuying = GroupBuying.builder().round(1).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(LocalDateTime.now().minusDays(1)).endAt(LocalDateTime.now().plusDays(1)).build();
        Order order = Order.builder().groupBuying(groupBuying).user(owner).deliveryAddress("서울")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now()).build();
        ReflectionTestUtils.setField(order, "oid", OID);
        Payment payment = Payment.builder().order(order).amount(99000).requestedAt(LocalDateTime.now())
                .pgProvider(PgProvider.LOSS_PAYMENTS).build();
        ReflectionTestUtils.setField(payment, "paymentId", PAYMENT_ID);
        ReflectionTestUtils.setField(payment, "status", status);
        if (status == PaymentStatus.SUCCESS) {
            ReflectionTestUtils.setField(payment, "txid", TXID);
            ReflectionTestUtils.setField(payment, "approvedAt", LocalDateTime.now());
        }
        return payment;
    }

    // PaymentRequest에는 equals가 없으므로 같은 객체를 재사용해야 스텁 인자가 일치한다.
    private final PaymentRequest request = PaymentRequest.builder().oid(OID).amount(99000).pgProvider(PgProvider.LOSS_PAYMENTS).build();

    private PaymentStart newlyStarted() {
        return PaymentStart.created(PaymentResponse.from(payment(UID, PaymentStatus.PENDING)));
    }

    @Test
    @DisplayName("성공: begin → PG 호출 → complete 순서이고, complete가 돌려준 SUCCESS 응답이 created=true로 반환된다")
    void success_flow() {
        PaymentResponse completed = PaymentResponse.from(payment(UID, PaymentStatus.SUCCESS));
        given(paymentTransactionService.begin(UID, request)).willReturn(newlyStarted());
        given(paymentGateway.approvePayment(PgProvider.LOSS_PAYMENTS, 99000)).willReturn(TXID);
        given(paymentTransactionService.complete(OID, PAYMENT_ID, TXID)).willReturn(completed);

        PaymentResult result = paymentService.requestPayment(UID, request);

        assertThat(result.isCreated()).isTrue();
        assertThat(result.getPaymentResponse()).isSameAs(completed);
        assertThat(result.getPaymentResponse().getStatus()).isEqualTo(PaymentStatus.SUCCESS);   // PENDING 응답이 아니다
        InOrder inOrder = inOrder(paymentTransactionService, paymentGateway);
        inOrder.verify(paymentTransactionService).begin(UID, request);
        inOrder.verify(paymentGateway).approvePayment(PgProvider.LOSS_PAYMENTS, 99000);
        inOrder.verify(paymentTransactionService).complete(OID, PAYMENT_ID, TXID);
        verify(paymentTransactionService, never()).fail(anyLong(), anyLong());
    }

    @Test
    @DisplayName("이미 성공한 결제가 있으면(begin이 기존 결제를 돌려줌) PG를 호출하지 않고 created=false로 반환한다")
    void existingSuccess_skipsGateway() {
        PaymentResponse existing = PaymentResponse.from(payment(UID, PaymentStatus.SUCCESS));
        given(paymentTransactionService.begin(UID, request)).willReturn(PaymentStart.existing(existing));

        PaymentResult result = paymentService.requestPayment(UID, request);

        assertThat(result.isCreated()).isFalse();
        assertThat(result.getPaymentResponse()).isSameAs(existing);
        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        verify(paymentTransactionService, never()).complete(anyLong(), anyLong(), anyLong());
        verify(paymentTransactionService, never()).fail(anyLong(), anyLong());
    }

    @Test
    @DisplayName("PG 실패: fail로 보상한 뒤 PgServiceUnavailableException을 그대로 다시 던지고 complete는 호출하지 않는다")
    void pgFailure_compensatesAndRethrows() {
        given(paymentTransactionService.begin(UID, request)).willReturn(newlyStarted());
        given(paymentGateway.approvePayment(any(), anyInt())).willThrow(new PgServiceUnavailableException());

        assertThatThrownBy(() -> paymentService.requestPayment(UID, request))
                .isInstanceOf(PgServiceUnavailableException.class);

        verify(paymentTransactionService).fail(OID, PAYMENT_ID);
        verify(paymentTransactionService, never()).complete(anyLong(), anyLong(), anyLong());
        InOrder inOrder = inOrder(paymentGateway, paymentTransactionService);
        inOrder.verify(paymentGateway).approvePayment(any(), anyInt());
        inOrder.verify(paymentTransactionService).fail(OID, PAYMENT_ID);
    }

    @Test
    @DisplayName("begin이 거절하면(예: PAYMENT_IN_PROGRESS) 그대로 전파하고 PG·complete·fail은 호출하지 않는다")
    void beginRejects_propagates() {
        given(paymentTransactionService.begin(UID, request))
                .willThrow(new BusinessException(ErrorCode.PAYMENT_IN_PROGRESS));

        assertThatThrownBy(() -> paymentService.requestPayment(UID, request)).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PAYMENT_IN_PROGRESS);

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        verify(paymentTransactionService, never()).complete(anyLong(), anyLong(), anyLong());
        verify(paymentTransactionService, never()).fail(anyLong(), anyLong());
    }

    @Test
    @DisplayName("PG는 성공했는데 complete가 실패하면(있어서는 안 되는 상태) 예외를 전파하고 fail로 보상하지 않는다 (PG가 이미 승인했기 때문)")
    void completeFails_doesNotCompensate() {
        given(paymentTransactionService.begin(UID, request)).willReturn(newlyStarted());
        given(paymentGateway.approvePayment(any(), anyInt())).willReturn(TXID);
        given(paymentTransactionService.complete(OID, PAYMENT_ID, TXID)).willThrow(new IllegalStateException());

        assertThatThrownBy(() -> paymentService.requestPayment(UID, request)).isInstanceOf(IllegalStateException.class);

        verify(paymentTransactionService, never()).fail(anyLong(), anyLong());
    }

    // ---------- getPayment ----------

    @Test
    @DisplayName("getPayment: 본인 결제는 응답으로 돌려준다")
    void getPayment_owner() {
        given(paymentRepository.findWithOrderAndUserByPaymentId(PAYMENT_ID))
                .willReturn(Optional.of(payment(UID, PaymentStatus.SUCCESS)));

        PaymentResponse response = paymentService.getPayment(UID, PAYMENT_ID);

        assertThat(response.getPaymentId()).isEqualTo(PAYMENT_ID);
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
    }

    @Test
    @DisplayName("getPayment: 없으면 404, 다른 사용자의 결제는 403")
    void getPayment_notFound_and_forbidden() {
        given(paymentRepository.findWithOrderAndUserByPaymentId(PAYMENT_ID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> paymentService.getPayment(UID, PAYMENT_ID)).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);

        given(paymentRepository.findWithOrderAndUserByPaymentId(PAYMENT_ID))
                .willReturn(Optional.of(payment(999L, PaymentStatus.SUCCESS)));
        assertThatThrownBy(() -> paymentService.getPayment(UID, PAYMENT_ID)).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);
    }
}
