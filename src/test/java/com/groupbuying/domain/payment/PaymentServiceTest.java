package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.exception.PgServiceUnavailableException;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.payment.dto.PaymentRequest;
import com.groupbuying.domain.payment.gateway.PaymentGateway;
import com.groupbuying.domain.user.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// 서비스는 LocalDateTime.now()를 직접 쓰므로 만료 여부는 주문 생성 시각을 지금 기준으로 멀리 과거/미래로 만들어 구분한다.
@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final Long UID = 1L;
    private static final Long OID = 10001L;
    private static final Long GID = 3L;
    private static final Long TXID = 9876543210123L;

    @Mock
    private PaymentGateway paymentGateway;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private GroupBuyingRepository groupBuyingRepository;
    @InjectMocks
    private PaymentService paymentService;

    private GroupBuying groupBuying;

    private Order order(long ownerUid, OrderStatus status, LocalDateTime createdAt) {
        User owner = User.builder().email("o@abc.com").password("hashed").name("주문자").build();
        ReflectionTestUtils.setField(owner, "uid", ownerUid);
        groupBuying = GroupBuying.builder().round(1).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(LocalDateTime.now().minusDays(1)).endAt(LocalDateTime.now().plusDays(1)).build();
        ReflectionTestUtils.setField(groupBuying, "gid", GID);
        ReflectionTestUtils.setField(groupBuying, "qtySold", 10);
        Order order = Order.builder().groupBuying(groupBuying).user(owner).deliveryAddress("서울")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(createdAt).build();
        ReflectionTestUtils.setField(order, "oid", OID);
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private Order aliveOrder() {
        return order(UID, OrderStatus.ORDER_CREATED, LocalDateTime.now().minusMinutes(1));
    }

    private PaymentRequest request(int amount) {
        return PaymentRequest.builder().oid(OID).amount(amount).pgProvider(PgProvider.LOSS_PAYMENTS).build();
    }

    private void givenOrder(Order order) {
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(paymentRepository.findByOrderOidAndStatus(OID, PaymentStatus.SUCCESS)).willReturn(Optional.empty());
    }

    private void givenSave() {
        given(paymentRepository.save(any(Payment.class))).willAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("성공: 결제 SUCCESS(txid·승인 시각), 주문 PAYMENT_COMPLETED, created=true, 재고는 그대로다")
    void success() {
        Order order = aliveOrder();
        givenOrder(order);
        givenSave();
        given(paymentGateway.approvePayment(PgProvider.LOSS_PAYMENTS, 99000)).willReturn(TXID);

        PaymentResult result = paymentService.requestPayment(UID, request(99000));

        assertThat(result.isCreated()).isTrue();
        assertThat(result.getPaymentResponse().getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(result.getPaymentResponse().getTxid()).isEqualTo(TXID);
        assertThat(result.getPaymentResponse().getOid()).isEqualTo(OID);
        assertThat(result.getPaymentResponse().getApprovedAt()).isNotNull();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(groupBuying.getQtySold()).isEqualTo(10);
    }

    @Test
    @DisplayName("순서: 결제를 PENDING으로 저장한 뒤에 PG를 호출한다")
    void savesPendingBeforeCallingGateway() {
        givenOrder(aliveOrder());
        given(paymentRepository.save(any(Payment.class))).willAnswer(inv -> {
            Payment saved = inv.getArgument(0);
            assertThat(saved.getStatus()).isEqualTo(PaymentStatus.PENDING);
            return saved;
        });
        given(paymentGateway.approvePayment(any(), org.mockito.ArgumentMatchers.anyInt())).willReturn(TXID);

        paymentService.requestPayment(UID, request(99000));

        InOrder inOrder = inOrder(paymentRepository, paymentGateway);
        inOrder.verify(paymentRepository).save(any(Payment.class));
        inOrder.verify(paymentGateway).approvePayment(PgProvider.LOSS_PAYMENTS, 99000);
    }

    @Test
    @DisplayName("PG 실패: 결제 FAILED, 주문 CANCELLED, 재고 복구 후 PgServiceUnavailableException을 다시 던진다")
    void pgFailure_compensatesAndRethrows() {
        Order order = aliveOrder();
        givenOrder(order);
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);
        given(paymentRepository.save(any(Payment.class))).willAnswer(inv -> inv.getArgument(0));
        given(paymentGateway.approvePayment(any(), org.mockito.ArgumentMatchers.anyInt()))
                .willThrow(new PgServiceUnavailableException());

        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000)))
                .isInstanceOf(PgServiceUnavailableException.class);

        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(captor.getValue().getTxid()).isNull();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelledAt()).isNotNull();
        verify(groupBuyingRepository).releaseStockIfPossible(GID, 1);
    }

    @Test
    @DisplayName("이미 SUCCESS 결제가 있으면 PG를 호출하지 않고 기존 결제를 created=false로 반환한다 (주문 상태 검사보다 먼저)")
    void existingSuccess_returnsExistingWithoutGateway() {
        Order paidOrder = order(UID, OrderStatus.PAYMENT_COMPLETED, LocalDateTime.now().minusHours(2));
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(paidOrder));
        Payment existing = Payment.builder().order(paidOrder).amount(99000).pgProvider(PgProvider.CACAO_PAY)
                .requestedAt(LocalDateTime.now().minusHours(1)).build();
        existing.approve(TXID, LocalDateTime.now().minusHours(1));
        given(paymentRepository.findByOrderOidAndStatus(OID, PaymentStatus.SUCCESS)).willReturn(Optional.of(existing));

        PaymentResult result = paymentService.requestPayment(UID, request(1));

        assertThat(result.isCreated()).isFalse();
        assertThat(result.getPaymentResponse().getTxid()).isEqualTo(TXID);
        assertThat(result.getPaymentResponse().getPgProvider()).isEqualTo(PgProvider.CACAO_PAY);
        verify(paymentGateway, never()).approvePayment(any(), org.mockito.ArgumentMatchers.anyInt());
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("없는 주문은 RESOURCE_NOT_FOUND, 타인 주문은 FORBIDDEN_ACCESS (저장·PG 호출 없음)")
    void notFound_and_otherUser() {
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);

        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order(999L, OrderStatus.ORDER_CREATED, LocalDateTime.now())));
        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);

        verify(paymentRepository, never()).save(any());
        verify(paymentGateway, never()).approvePayment(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("ORDER_CREATED가 아닌 주문(CANCELLED, PAYMENT_COMPLETED인데 성공 결제 없음)은 ALREADY_PROCESSED_ORDER")
    void notOrderCreated_throwsAlreadyProcessed() {
        givenOrder(order(UID, OrderStatus.CANCELLED, LocalDateTime.now().minusMinutes(1)));
        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        givenOrder(order(UID, OrderStatus.PAYMENT_COMPLETED, LocalDateTime.now().minusMinutes(1)));
        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        verify(paymentRepository, never()).save(any());
        verify(paymentGateway, never()).approvePayment(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("만료된 주문은 ORDER_EXPIRED이고 결제 기록·PG 호출이 없으며 주문은 그대로다")
    void expired_throwsAndTouchesNothing() {
        Order expired = order(UID, OrderStatus.ORDER_CREATED, LocalDateTime.now().minusMinutes(6));
        givenOrder(expired);

        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ORDER_EXPIRED);

        assertThat(expired.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(groupBuying.getQtySold()).isEqualTo(10);
        verify(paymentRepository, never()).save(any());
        verify(paymentGateway, never()).approvePayment(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("금액이 주문 총액과 1이라도 다르면 PAYMENT_AMOUNT_MISMATCH (결제 기록·PG 호출 없음)")
    void amountMismatch_throws() {
        givenOrder(aliveOrder());
        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(98999))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.PAYMENT_AMOUNT_MISMATCH);

        givenOrder(aliveOrder());
        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99001))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.PAYMENT_AMOUNT_MISMATCH);

        verify(paymentRepository, never()).save(any());
        verify(paymentGateway, never()).approvePayment(any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("검사 순서: 만료가 금액 불일치보다 먼저 판정된다")
    void expired_beforeAmountMismatch() {
        givenOrder(order(UID, OrderStatus.ORDER_CREATED, LocalDateTime.now().minusMinutes(6)));

        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(1))).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ORDER_EXPIRED);
    }

    @Test
    @DisplayName("잠금: 첫 조회는 주문 잠금 조회이고, 잠금 없는 findByOid는 쓰지 않는다")
    void locksOrderFirst() {
        givenOrder(aliveOrder());
        givenSave();
        given(paymentGateway.approvePayment(any(), org.mockito.ArgumentMatchers.anyInt())).willReturn(TXID);

        paymentService.requestPayment(UID, request(99000));

        verify(orderRepository).findByOidOnPessimisticLock(OID);
        verify(orderRepository, never()).findByOid(any());
    }

    @Test
    @DisplayName("PG 실패 보상: 주문을 먼저 잠그고 그 다음에 재고 복구 쿼리를 호출한다 (공동구매 조회는 하지 않는다)")
    void pgFailure_locksOrderThenReleasesStock() {
        Order order = aliveOrder();
        givenOrder(order);
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);
        givenSave();
        given(paymentGateway.approvePayment(any(), org.mockito.ArgumentMatchers.anyInt()))
                .willThrow(new PgServiceUnavailableException());

        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000)))
                .isInstanceOf(PgServiceUnavailableException.class);

        InOrder inOrder = inOrder(orderRepository, groupBuyingRepository);
        inOrder.verify(orderRepository).findByOidOnPessimisticLock(OID);
        inOrder.verify(groupBuyingRepository).releaseStockIfPossible(GID, 1);
        verify(groupBuyingRepository, never()).findById(any());
    }

    @Test
    @DisplayName("PG 실패 보상: 재고 복구 쿼리가 0행이면(정합성 위반) PG 예외 대신 IllegalStateException을 던져 보상 전체가 롤백되게 한다")
    void pgFailure_releaseAffectsNoRow_throwsIllegalState() {
        givenOrder(aliveOrder());
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(0);
        givenSave();
        given(paymentGateway.approvePayment(any(), org.mockito.ArgumentMatchers.anyInt()))
                .willThrow(new PgServiceUnavailableException());

        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("PG 성공이거나 검증에서 거절되면 재고를 바꾸지 않는다 (복구 쿼리를 호출하지 않는다)")
    void stockUntouched_unlessCompensating() {
        givenOrder(aliveOrder());
        givenSave();
        given(paymentGateway.approvePayment(any(), org.mockito.ArgumentMatchers.anyInt())).willReturn(TXID);
        paymentService.requestPayment(UID, request(99000));

        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order(UID, OrderStatus.CANCELLED, LocalDateTime.now())));
        assertThatThrownBy(() -> paymentService.requestPayment(UID, request(99000)))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        verify(groupBuyingRepository, never()).releaseStockIfPossible(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyInt());
    }
}
