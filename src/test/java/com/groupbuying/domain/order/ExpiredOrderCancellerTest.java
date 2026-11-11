package com.groupbuying.domain.order;

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.payment.PaymentRepository;
import com.groupbuying.domain.payment.PaymentStatus;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// 만료 주문 한 건의 취소(주문 잠금 → 만료·상태 재확인 → 취소 → 재고 복구 쿼리). 시각을 고정해 경계를 검증한다.
@ExtendWith(MockitoExtension.class)
class ExpiredOrderCancellerTest {

    private static final Long OID = 10L;
    private static final Long GID = 3L;
    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 8, 21, 12, 0, 0);

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private GroupBuyingRepository groupBuyingRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @InjectMocks
    private ExpiredOrderCanceller canceller;

    private GroupBuying groupBuying(int qtySold) {
        GroupBuying groupBuying = GroupBuying.builder().round(1).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(CREATED.minusDays(1)).endAt(CREATED.plusDays(1)).build();
        ReflectionTestUtils.setField(groupBuying, "gid", GID);
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying;
    }

    private Order order(OrderStatus status) {
        User owner = User.builder().email("o@abc.com").password("hashed").name("주문자").build();
        Order order = Order.builder().groupBuying(groupBuying(10)).user(owner).deliveryAddress("주소")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(CREATED).build();
        ReflectionTestUtils.setField(order, "oid", OID);
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    @Test
    @DisplayName("만료된 ORDER_CREATED 주문은 true: CANCELLED가 되고 취소 시각은 now, 재고 복구 쿼리를 gid와 주문 수량으로 호출한다")
    void expired_isCancelled() {
        Order order = order(OrderStatus.ORDER_CREATED);
        LocalDateTime now = order.getExpiresAt().plusSeconds(1);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);

        boolean result = canceller.cancelIfExpired(OID, now);

        assertThat(result).isTrue();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelledAt()).isEqualTo(now);
        verify(groupBuyingRepository).releaseStockIfPossible(GID, 1);
    }

    @Test
    @DisplayName("경계: now가 만료 시각과 같으면 만료다(true), 1초 전이면 아직 만료 전이다(false)")
    void boundary_expiresAtIsExpired() {
        Order atBoundary = order(OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(atBoundary));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);
        assertThat(canceller.cancelIfExpired(OID, atBoundary.getExpiresAt())).isTrue();

        Order justBefore = order(OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(justBefore));
        assertThat(canceller.cancelIfExpired(OID, justBefore.getExpiresAt().minusSeconds(1))).isFalse();
        assertThat(justBefore.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        verify(groupBuyingRepository, times(1)).releaseStockIfPossible(GID, 1);   // 경계 정각 한 번만 호출됨
    }

    @Test
    @DisplayName("아직 만료되지 않은 주문은 false: 상태를 바꾸지 않고 재고도 건드리지 않는다")
    void notYetExpired_returnsFalse() {
        Order order = order(OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));

        boolean result = canceller.cancelIfExpired(OID, order.getExpiresAt().minusMinutes(1));

        assertThat(result).isFalse();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(order.getCancelledAt()).isNull();
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }

    @Test
    @DisplayName("잠근 뒤 이미 취소됐거나 결제 완료인 주문은 예외 없이 false로 건너뛴다 (다른 트랜잭션이 먼저 처리한 정상 상황)")
    void alreadyProcessed_isSkippedWithoutException() {
        Order cancelled = order(OrderStatus.CANCELLED);
        Order paid = order(OrderStatus.PAYMENT_COMPLETED);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(cancelled), Optional.of(paid));
        LocalDateTime now = cancelled.getExpiresAt().plusMinutes(10);

        assertThat(canceller.cancelIfExpired(OID, now)).isFalse();
        assertThat(canceller.cancelIfExpired(OID, now)).isFalse();

        assertThat(paid.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }

    @Test
    @DisplayName("주문이 없으면(그 사이 사라졌으면) false")
    void orderMissing_returnsFalse() {
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.empty());

        assertThat(canceller.cancelIfExpired(OID, CREATED)).isFalse();
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }

    @Test
    @DisplayName("주문 잠금 조회는 한 번만 하고, 잠금 없는 findByOid와 공동구매 조회는 쓰지 않는다")
    void locksOrderOnlyOnce_noPlainReads() {
        Order order = order(OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);

        canceller.cancelIfExpired(OID, order.getExpiresAt().plusSeconds(1));

        verify(orderRepository, times(1)).findByOidOnPessimisticLock(OID);
        verify(orderRepository, never()).findByOid(any());
        verify(groupBuyingRepository, never()).findById(any());
    }

    @Test
    @DisplayName("순서: 주문 잠금 → 재고 복구 쿼리")
    void locksOrderThenReleasesStock() {
        Order order = order(OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(1);

        canceller.cancelIfExpired(OID, order.getExpiresAt().plusSeconds(1));

        InOrder inOrder = inOrder(orderRepository, groupBuyingRepository);
        inOrder.verify(orderRepository).findByOidOnPessimisticLock(OID);
        inOrder.verify(groupBuyingRepository).releaseStockIfPossible(GID, 1);
    }

    @Test
    @DisplayName("재고 복구 쿼리가 0행이면(정합성 위반) 조용히 넘어가지 않고 IllegalStateException을 던진다")
    void releaseAffectsNoRow_throwsIllegalState() {
        Order order = order(OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(groupBuyingRepository.releaseStockIfPossible(GID, 1)).willReturn(0);

        assertThatThrownBy(() -> canceller.cancelIfExpired(OID, order.getExpiresAt().plusSeconds(1)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("결제가 진행 중(PENDING 결제 있음)이면 만료됐어도 취소하지 않고 false로 건너뛴다 (결제가 끝나면 다음 주기에 정리된다)")
    void pendingPayment_isSkipped() {
        Order order = order(OrderStatus.ORDER_CREATED);
        given(orderRepository.findByOidOnPessimisticLock(OID)).willReturn(Optional.of(order));
        given(paymentRepository.existsByOrderOidAndStatus(OID, PaymentStatus.PENDING)).willReturn(true);

        boolean result = canceller.cancelIfExpired(OID, order.getExpiresAt().plusMinutes(1));

        assertThat(result).isFalse();
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(order.getCancelledAt()).isNull();
        verify(groupBuyingRepository, never()).releaseStockIfPossible(anyLong(), anyInt());
    }
}
