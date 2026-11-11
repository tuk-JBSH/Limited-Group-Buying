package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.payment.dto.PaymentRequest;
import com.groupbuying.domain.payment.dto.PaymentResponse;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// 결제의 단계별 트랜잭션: begin(검증 + PENDING 저장), complete(승인 반영), fail(실패 보상).
// 서비스는 LocalDateTime.now()를 직접 쓰므로 만료 여부는 주문 생성 시각을 지금 기준으로 멀리 과거/미래로 만들어 구분한다.
@ExtendWith(MockitoExtension.class)
class PaymentTransactionServiceTest {

    private static final Long UID = 1L;
    private static final Long OID = 10001L;
    private static final Long GID = 3L;
    private static final Long PAYMENT_ID = 5001L;
    private static final Long TXID = 9876543210123L;

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private GroupBuyingRepository groupBuyingRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @InjectMocks
    private PaymentTransactionService service;

    private Order order(long ownerUid, OrderStatus status, LocalDateTime createdAt) {
        User owner = User.builder().email("o@abc.com").password("hashed").name("주문자").build();
        ReflectionTestUtils.setField(owner, "uid", ownerUid);
        GroupBuying groupBuying = GroupBuying.builder().round(1).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(LocalDateTime.now().minusDays(1)).endAt(LocalDateTime.now().plusDays(1)).build();
        ReflectionTestUtils.setField(groupBuying, "gid", GID);
        Order order = Order.builder().groupBuying(groupBuying).user(owner).deliveryAddress("서울")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(createdAt).build();
        ReflectionTestUtils.setField(order, "oid", OID);
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private Order aliveOrder() {
        return order(UID, OrderStatus.ORDER_CREATED, LocalDateTime.now().minusMinutes(1));
    }

    private Payment payment(Order order, PaymentStatus status) {
        Payment payment = Payment.builder().order(order).amount(99000).requestedAt(LocalDateTime.now())
                .pgProvider(PgProvider.LOSS_PAYMENTS).build();
        ReflectionTestUtils.setField(payment, "paymentId", PAYMENT_ID);
        ReflectionTestUtils.setField(payment, "status", status);
        return payment;
    }

    private PaymentRequest request(int amount) {
        return PaymentRequest.builder().oid(OID).amount(amount).pgProvider(PgProvider.LOSS_PAYMENTS).build();
    }

    private void givenOrderWithoutPayments(Order order) {
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(paymentRepository.findByOrderOidAndStatus(OID, PaymentStatus.SUCCESS)).willReturn(Optional.empty());
        given(paymentRepository.existsByOrderOidAndStatus(OID, PaymentStatus.PENDING)).willReturn(false);
    }

    private void givenSavedWithId() {
        given(paymentRepository.save(any(Payment.class))).willAnswer(inv -> {
            Payment saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "paymentId", PAYMENT_ID);
            return saved;
        });
    }

    // ---------- begin ----------

    @Test
    @DisplayName("begin 성공: PENDING 결제를 저장해 새로 시작한다 (paymentId·oid 반환, 승인 전이라 txid·승인 시각 없음, 주문은 그대로)")
    void begin_success_savesPending() {
        Order order = aliveOrder();
        givenOrderWithoutPayments(order);
        givenSavedWithId();

        LocalDateTime before = LocalDateTime.now();
        PaymentStart start = service.begin(UID, request(99000));
        LocalDateTime after = LocalDateTime.now();

        assertThat(start.isCreated()).isTrue();
        assertThat(start.getPaymentId()).isEqualTo(PAYMENT_ID);
        assertThat(start.getOid()).isEqualTo(OID);
        assertThat(start.getPaymentResponse().getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(start.getPaymentResponse().getTxid()).isNull();
        assertThat(start.getPaymentResponse().getApprovedAt()).isNull();

        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(captor.capture());
        Payment saved = captor.getValue();
        assertThat(saved.getAmount()).isEqualTo(99000);
        assertThat(saved.getPgProvider()).isEqualTo(PgProvider.LOSS_PAYMENTS);
        assertThat(saved.getRequestedAt()).isBetween(before, after);   // 결제 요청 시각이지 주문 생성 시각이 아니다
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }

    @Test
    @DisplayName("begin: 첫 조회는 주문 잠금 조회이고, 잠금 없는 findByOid는 쓰지 않는다")
    void begin_locksOrderFirst() {
        givenOrderWithoutPayments(aliveOrder());
        givenSavedWithId();

        service.begin(UID, request(99000));

        InOrder inOrder = inOrder(orderRepository, paymentRepository);
        inOrder.verify(orderRepository).findByOidOnPessimisticLock(OID);
        inOrder.verify(paymentRepository).findByOrderOidAndStatus(OID, PaymentStatus.SUCCESS);
        verify(orderRepository, never()).findByOid(any());
    }

    @Test
    @DisplayName("begin: 없는 주문은 404, 다른 사용자의 주문은 403이고 결제를 저장하지 않는다")
    void begin_notFound_and_forbidden() {
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.begin(UID, request(99000))).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);

        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order(999L, OrderStatus.ORDER_CREATED, LocalDateTime.now())));
        assertThatThrownBy(() -> service.begin(UID, request(99000))).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);

        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("begin: 이미 SUCCESS 결제가 있으면 새로 만들지 않고 기존 결제를 돌려준다 (PENDING 확인보다 먼저)")
    void begin_existingSuccess_returnsExisting() {
        Order paid = order(UID, OrderStatus.PAYMENT_COMPLETED, LocalDateTime.now().minusMinutes(1));
        Payment success = payment(paid, PaymentStatus.SUCCESS);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(paid));
        given(paymentRepository.findByOrderOidAndStatus(OID, PaymentStatus.SUCCESS)).willReturn(Optional.of(success));

        PaymentStart start = service.begin(UID, request(99000));

        assertThat(start.isCreated()).isFalse();
        assertThat(start.getPaymentResponse().getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(paymentRepository, never()).existsByOrderOidAndStatus(any(), any());
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("begin: PENDING 결제가 이미 있으면 PAYMENT_IN_PROGRESS이고 결제를 저장하지 않는다 (같은 주문의 이중 승인 방지)")
    void begin_pendingExists_throwsInProgress() {
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(aliveOrder()));
        given(paymentRepository.findByOrderOidAndStatus(OID, PaymentStatus.SUCCESS)).willReturn(Optional.empty());
        given(paymentRepository.existsByOrderOidAndStatus(OID, PaymentStatus.PENDING)).willReturn(true);

        assertThatThrownBy(() -> service.begin(UID, request(99000))).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PAYMENT_IN_PROGRESS);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("begin: ORDER_CREATED가 아니면(취소됨·결제 완료인데 SUCCESS 기록 없음) ALREADY_PROCESSED_ORDER")
    void begin_notCreatedStatus_throws() {
        for (OrderStatus status : new OrderStatus[]{OrderStatus.CANCELLED, OrderStatus.PAYMENT_COMPLETED}) {
            givenOrderWithoutPayments(order(UID, status, LocalDateTime.now().minusMinutes(1)));
            assertThatThrownBy(() -> service.begin(UID, request(99000))).isInstanceOf(BusinessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);
        }
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("begin: 결제 기한이 지난 주문은 ORDER_EXPIRED이고 결제를 저장하지 않는다")
    void begin_expired_throws() {
        givenOrderWithoutPayments(order(UID, OrderStatus.ORDER_CREATED, LocalDateTime.now().minusMinutes(6)));

        assertThatThrownBy(() -> service.begin(UID, request(99000))).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ORDER_EXPIRED);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("begin: 금액이 주문 금액과 다르면(±1) PAYMENT_AMOUNT_MISMATCH이고 결제를 저장하지 않는다")
    void begin_amountMismatch_throws() {
        givenOrderWithoutPayments(aliveOrder());

        assertThatThrownBy(() -> service.begin(UID, request(98999))).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        assertThatThrownBy(() -> service.begin(UID, request(99001))).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("begin 검사 순서: 만료가 금액 불일치보다 먼저 판정된다")
    void begin_expired_beforeAmountMismatch() {
        givenOrderWithoutPayments(order(UID, OrderStatus.ORDER_CREATED, LocalDateTime.now().minusMinutes(6)));

        assertThatThrownBy(() -> service.begin(UID, request(1))).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ORDER_EXPIRED);
    }

    // ---------- complete ----------

    @Test
    @DisplayName("complete: 결제 SUCCESS(txid·승인 시각), 주문 PAYMENT_COMPLETED, 재고는 건드리지 않는다")
    void complete_approvesPaymentAndOrder_withoutTouchingStock() {
        Order order = aliveOrder();
        Payment pending = payment(order, PaymentStatus.PENDING);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.of(pending));

        PaymentResponse response = service.complete(OID, PAYMENT_ID, TXID);

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.getTxid()).isEqualTo(TXID);
        assertThat(response.getApprovedAt()).isNotNull();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());   // 성공하면 재고는 차감된 채로 둔다
    }

    @Test
    @DisplayName("complete: 주문을 먼저 잠그고 그 다음에 결제를 읽는다")
    void complete_locksOrderFirst() {
        Order order = aliveOrder();
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.of(payment(order, PaymentStatus.PENDING)));

        service.complete(OID, PAYMENT_ID, TXID);

        InOrder inOrder = inOrder(orderRepository, paymentRepository);
        inOrder.verify(orderRepository).findByOidOnPessimisticLock(OID);
        inOrder.verify(paymentRepository).findById(PAYMENT_ID);
    }

    @Test
    @DisplayName("complete: 주문이나 결제가 없으면 RESOURCE_NOT_FOUND")
    void complete_notFound_throws() {
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.complete(OID, PAYMENT_ID, TXID)).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);

        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(aliveOrder()));
        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.complete(OID, PAYMENT_ID, TXID)).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    @DisplayName("complete: 그 사이 주문이 취소돼 있으면(있어서는 안 되는 상태) ALREADY_PROCESSED_ORDER로 주문을 완료하지 않는다")
    void complete_orderNotCreated_throws() {
        Order cancelled = order(UID, OrderStatus.CANCELLED, LocalDateTime.now().minusMinutes(1));
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(cancelled));
        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.of(payment(cancelled, PaymentStatus.PENDING)));

        assertThatThrownBy(() -> service.complete(OID, PAYMENT_ID, TXID)).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);
        assertThat(cancelled.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    // ---------- fail ----------

    @Test
    @DisplayName("fail: 결제 FAILED(txid 없음), 주문 CANCELLED, 재고 복구 쿼리를 gid와 수량으로 호출한다")
    void fail_compensates() {
        Order order = aliveOrder();
        Payment pending = payment(order, PaymentStatus.PENDING);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.of(pending));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);

        service.fail(OID, PAYMENT_ID);

        assertThat(pending.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(pending.getTxid()).isNull();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelledAt()).isNotNull();
        verify(groupBuyingRepository).releaseStockIfPossible(GID, 1);
    }

    @Test
    @DisplayName("fail: 주문을 먼저 잠그고 그 다음에 재고 복구 쿼리를 호출한다")
    void fail_locksOrderThenReleasesStock() {
        Order order = aliveOrder();
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.of(payment(order, PaymentStatus.PENDING)));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);

        service.fail(OID, PAYMENT_ID);

        InOrder inOrder = inOrder(orderRepository, groupBuyingRepository);
        inOrder.verify(orderRepository).findByOidOnPessimisticLock(OID);
        inOrder.verify(groupBuyingRepository).releaseStockIfPossible(GID, 1);
    }

    @Test
    @DisplayName("fail: 재고 복구 쿼리가 0행이면(정합성 위반) IllegalStateException")
    void fail_releaseAffectsNoRow_throwsIllegalState() {
        Order order = aliveOrder();
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.of(payment(order, PaymentStatus.PENDING)));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(0);

        assertThatThrownBy(() -> service.fail(OID, PAYMENT_ID)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("fail: 주문이나 결제가 없으면 RESOURCE_NOT_FOUND이고 재고를 건드리지 않는다")
    void fail_notFound_throws() {
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.fail(OID, PAYMENT_ID)).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);

        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(aliveOrder()));
        given(paymentRepository.findById(PAYMENT_ID)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.fail(OID, PAYMENT_ID)).isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.RESOURCE_NOT_FOUND);

        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }
}
