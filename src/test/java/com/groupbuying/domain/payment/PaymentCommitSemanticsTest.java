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
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;

// 이 클래스는 일부러 @Transactional을 붙이지 않는다.
// 테스트 전체가 한 트랜잭션이면 서비스가 거기에 합류해서 "커밋됐는지 롤백됐는지"를 구분할 수 없기 때문이다.
// 서비스가 실제로 커밋·롤백한 결과를 각 저장소 호출(별도 트랜잭션)로 다시 읽어 확인하고, 만든 데이터는 직접 지운다.
@SpringBootTest
class PaymentCommitSemanticsTest {

    @Autowired
    private PaymentService paymentService;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private GroupBuyingRepository groupBuyingRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private com.groupbuying.domain.order.OrderService orderService;
    @MockitoBean
    private PaymentGateway paymentGateway;

    private User sellerUser;
    private User buyer;
    private Seller seller;
    private Product product;
    private GroupBuying groupBuying;
    private Order order;

    @BeforeEach
    void setUp() {
        String key = UUID.randomUUID().toString().substring(0, 8);
        sellerUser = userRepository.save(User.builder().email("s-" + key + "@abc.com").password("hashed").name("판매자").build());
        buyer = userRepository.save(User.builder().email("b-" + key + "@abc.com").password("hashed").name("구매자").build());
        seller = sellerRepository.save(Seller.builder().businessNum("BN-" + key).storeName("상점").user(sellerUser).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        LocalDateTime now = LocalDateTime.now();
        groupBuying = GroupBuying.builder().seller(seller).product(product).round(1).qtyLimited(100)
                .priceGroupbuying(99000).discountRate(34.0).startAt(now.minusDays(1)).endAt(now.plusDays(1)).build();
        org.springframework.test.util.ReflectionTestUtils.setField(groupBuying, "qtySold", 10);
        groupBuying = groupBuyingRepository.save(groupBuying);
        order = orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying).deliveryAddress("서울")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(now.minusMinutes(1)).build());
    }

    @AfterEach
    void tearDown() {
        paymentRepository.deleteAll(paymentRepository.findAll().stream()
                .filter(p -> p.getOrder().getOid().equals(order.getOid())).toList());
        orderRepository.deleteById(order.getOid());
        groupBuyingRepository.deleteById(groupBuying.getGid());
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteById(buyer.getUid());
        userRepository.deleteById(sellerUser.getUid());
    }

    private PaymentRequest request(int amount) {
        return PaymentRequest.builder().oid(order.getOid()).amount(amount).pgProvider(PgProvider.LOSS_PAYMENTS).build();
    }

    private Order reloadOrder() {
        return orderRepository.findById(order.getOid()).orElseThrow();
    }

    private int qtySold() {
        return groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
    }

    private long paymentCount() {
        return paymentRepository.findAll().stream().filter(p -> p.getOrder().getOid().equals(order.getOid())).count();
    }

    @Test
    @DisplayName("PG 실패는 예외로 끝나지만 FAILED 결제 기록, 주문 취소, 재고 복구는 롤백되지 않고 커밋된다")
    void pgFailure_isCommittedDespiteException() {
        given(paymentGateway.approvePayment(any(), anyInt())).willThrow(new PgServiceUnavailableException());

        assertThatThrownBy(() -> paymentService.requestPayment(buyer.getUid(), request(99000)))
                .isInstanceOf(PgServiceUnavailableException.class);

        assertThat(paymentRepository.findAll().stream().filter(p -> p.getOrder().getOid().equals(order.getOid())).toList())
                .hasSize(1).allSatisfy(p -> assertThat(p.getStatus()).isEqualTo(PaymentStatus.FAILED));
        Order saved = reloadOrder();
        assertThat(saved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(saved.getCancelledAt()).isNotNull();
        assertThat(qtySold()).isEqualTo(9);
    }

    @Test
    @DisplayName("성공 결제는 커밋되고 주문이 PAYMENT_COMPLETED가 되며, 같은 요청을 다시 보내면 새 결제 없이 기존 결제를 돌려준다")
    void success_isCommitted_andRepeatIsIdempotent() {
        given(paymentGateway.approvePayment(any(), anyInt())).willReturn(9876543210123L);

        PaymentResult first = paymentService.requestPayment(buyer.getUid(), request(99000));
        PaymentResult second = paymentService.requestPayment(buyer.getUid(), request(99000));

        assertThat(first.isCreated()).isTrue();
        assertThat(second.isCreated()).isFalse();
        assertThat(second.getPaymentResponse().getPaymentId()).isEqualTo(first.getPaymentResponse().getPaymentId());
        assertThat(paymentCount()).isEqualTo(1);
        assertThat(reloadOrder().getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(qtySold()).isEqualTo(10);
    }

    @Test
    @DisplayName("검증 실패(금액 불일치)는 결제 기록을 남기지 않고 주문·재고도 바꾸지 않는다")
    void validationFailure_leavesNoTrace() {
        assertThatThrownBy(() -> paymentService.requestPayment(buyer.getUid(), request(1)))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.PAYMENT_AMOUNT_MISMATCH);

        assertThat(paymentCount()).isZero();
        assertThat(reloadOrder().getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(qtySold()).isEqualTo(10);
    }

    @Test
    @DisplayName("PG 실패로 취소된 주문은 재요청해도 승인되지 않는다 (ALREADY_PROCESSED, 새 결제 기록 없음)")
    void afterFailure_retryIsRejected() {
        given(paymentGateway.approvePayment(any(), anyInt())).willThrow(new PgServiceUnavailableException());
        assertThatThrownBy(() -> paymentService.requestPayment(buyer.getUid(), request(99000)))
                .isInstanceOf(PgServiceUnavailableException.class);

        assertThatThrownBy(() -> paymentService.requestPayment(buyer.getUid(), request(99000)))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_PROCESSED_ORDER);

        assertThat(paymentCount()).isEqualTo(1);
        assertThat(qtySold()).isEqualTo(9);
    }

    @Test
    @DisplayName("PG를 호출하는 동안에는 트랜잭션이 없고(DB 커넥션을 쥐지 않는다), 이미 PENDING 결제가 커밋돼 있으며 주문은 아직 ORDER_CREATED다")
    void gatewayIsCalledOutsideTransaction_withCommittedPending() {
        AtomicBoolean transactionActive = new AtomicBoolean(true);
        AtomicBoolean pendingVisibleDuringCall = new AtomicBoolean(false);
        AtomicBoolean orderStillCreatedDuringCall = new AtomicBoolean(false);
        given(paymentGateway.approvePayment(any(), anyInt())).willAnswer(invocation -> {
            transactionActive.set(TransactionSynchronizationManager.isActualTransactionActive());
            // 테스트 스레드는 트랜잭션이 없으므로 아래 조회는 별도의 짧은 트랜잭션이다: 커밋된 값만 보인다.
            pendingVisibleDuringCall.set(paymentRepository.existsByOrderOidAndStatus(order.getOid(), PaymentStatus.PENDING));
            orderStillCreatedDuringCall.set(orderRepository.findById(order.getOid()).orElseThrow().getOrderStatus() == OrderStatus.ORDER_CREATED);
            return 9876543210123L;
        });

        paymentService.requestPayment(buyer.getUid(), request(99000));

        assertThat(transactionActive.get()).as("PG 호출이 트랜잭션 안에서 일어났다(커넥션을 쥔 채 PG를 기다린다)").isFalse();
        assertThat(pendingVisibleDuringCall.get()).as("PG 호출 전에 PENDING 결제가 커밋되지 않았다").isTrue();
        assertThat(orderStillCreatedDuringCall.get()).isTrue();
        assertThat(reloadOrder().getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
    }

    @Test
    @DisplayName("결제가 진행 중인 동안(PG 응답 대기) 같은 주문의 취소는 409이고 만료 배치는 건너뛴다. 결제는 정상으로 끝난다")
    void duringGatewayCall_cancelAndExpirationAreBlocked() {
        java.util.concurrent.atomic.AtomicReference<String> cancelOutcome = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicInteger expiredCancelled = new java.util.concurrent.atomic.AtomicInteger(-1);
        given(paymentGateway.approvePayment(any(), anyInt())).willAnswer(invocation -> {
            try {
                orderService.cancelOrder(buyer.getUid(), order.getOid());
                cancelOutcome.set("취소됨");
            } catch (com.groupbuying.common.exception.BusinessException e) {
                cancelOutcome.set(e.getErrorCode().name());
            }
            expiredCancelled.set(orderService.cancelExpiredOrders(order.getExpiresAt().plusMinutes(10)));
            return 9876543210123L;
        });

        paymentService.requestPayment(buyer.getUid(), request(99000));

        assertThat(cancelOutcome.get()).isEqualTo("PAYMENT_IN_PROGRESS");
        assertThat(expiredCancelled.get()).isZero();
        assertThat(reloadOrder().getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(qtySold()).isEqualTo(10);
    }
}
