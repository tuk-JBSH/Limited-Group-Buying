package com.groupbuying.domain.order;

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.payment.Payment;
import com.groupbuying.domain.payment.PaymentRepository;
import com.groupbuying.domain.payment.PgProvider;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

// 만료 주문 취소(cancelExpiredOrders): 시각을 고정해 경계·상태별 대상 선별·재고 복구를 DB로 검증한다.
@SpringBootTest
@Transactional
class OrderExpirationServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 21, 12, 0, 0);

    @Autowired
    private OrderService orderService;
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
    private EntityManager entityManager;
    @Autowired
    private PaymentRepository paymentRepository;

    private User buyer;
    private Seller seller;
    private Product product;
    private int round;

    @BeforeEach
    void setUp() {
        User sellerUser = userRepository.save(User.builder().email("s@abc.com").password("hashed").name("판매자").build());
        buyer = userRepository.save(User.builder().email("b@abc.com").password("hashed").name("구매자").build());
        seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        round = 0;
    }

    private GroupBuying groupBuying(int qtySold) {
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(++round).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(NOW.minusDays(1)).endAt(NOW.plusDays(1)).build());
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying;
    }

    // expiresAt = createdAt + 5분 이므로, 만료 시각을 기준으로 생성 시각을 역산한다
    private Order order(GroupBuying groupBuying, LocalDateTime expiresAt, OrderStatus status) {
        Order order = orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying)
                .deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000)
                .createdAt(expiresAt.minusMinutes(5)).build());
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private Order reload(Order order) {
        entityManager.flush();
        entityManager.clear();
        return orderRepository.findById(order.getOid()).orElseThrow();
    }

    private int qtySoldOf(GroupBuying groupBuying) {
        entityManager.flush();
        entityManager.clear();
        return groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
    }

    @Test
    @DisplayName("만료된 ORDER_CREATED 주문은 CANCELLED가 되고, 취소 시각은 전달한 now이며 재고가 복구된다")
    void expired_isCancelledAndStockRestored() {
        GroupBuying groupBuying = groupBuying(10);
        Order expired = order(groupBuying, NOW.minusMinutes(1), OrderStatus.ORDER_CREATED);

        int count = orderService.cancelExpiredOrders(NOW);

        assertThat(count).isEqualTo(1);
        Order saved = reload(expired);
        assertThat(saved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(saved.getCancelledAt()).isEqualTo(NOW);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(9);
    }

    @Test
    @DisplayName("경계: 만료 시각 정각은 만료로 보고 취소하고, 1초 뒤 만료되는 주문은 그대로 둔다")
    void boundary_expiresAtNowIsExpired_oneSecondLaterIsNot() {
        GroupBuying groupBuying = groupBuying(10);
        Order exactly = order(groupBuying, NOW, OrderStatus.ORDER_CREATED);
        Order notYet = order(groupBuying, NOW.plusSeconds(1), OrderStatus.ORDER_CREATED);

        int count = orderService.cancelExpiredOrders(NOW);

        assertThat(count).isEqualTo(1);
        assertThat(reload(exactly).getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(reload(notYet).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(9);
    }

    @Test
    @DisplayName("결제 완료된 주문은 만료 시각이 지나도 취소하지 않고 재고도 복구하지 않는다")
    void paymentCompleted_isUntouched() {
        GroupBuying groupBuying = groupBuying(10);
        Order paid = order(groupBuying, NOW.minusHours(1), OrderStatus.PAYMENT_COMPLETED);

        int count = orderService.cancelExpiredOrders(NOW);

        assertThat(count).isZero();
        Order saved = reload(paid);
        assertThat(saved.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(saved.getCancelledAt()).isNull();
        assertThat(qtySoldOf(groupBuying)).isEqualTo(10);
    }

    @Test
    @DisplayName("이미 취소된 주문은 다시 처리하지 않는다: 재고가 두 번 복구되지 않고 최초 취소 시각이 유지된다")
    void alreadyCancelled_isNotProcessedAgain() {
        GroupBuying groupBuying = groupBuying(10);
        Order cancelled = order(groupBuying, NOW.minusHours(1), OrderStatus.CANCELLED);
        ReflectionTestUtils.setField(cancelled, "cancelledAt", NOW.minusMinutes(30));

        int count = orderService.cancelExpiredOrders(NOW);

        assertThat(count).isZero();
        assertThat(reload(cancelled).getCancelledAt()).isEqualTo(NOW.minusMinutes(30));
        assertThat(qtySoldOf(groupBuying)).isEqualTo(10);
    }

    @Test
    @DisplayName("한 번 실행한 뒤 같은 시각으로 다시 실행하면 대상이 없고 재고는 한 번만 복구된다 (멱등)")
    void runTwice_restoresOnce() {
        GroupBuying groupBuying = groupBuying(10);
        order(groupBuying, NOW.minusMinutes(1), OrderStatus.ORDER_CREATED);

        int first = orderService.cancelExpiredOrders(NOW);
        entityManager.flush();
        entityManager.clear();
        int second = orderService.cancelExpiredOrders(NOW);

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
        assertThat(qtySoldOf(groupBuying)).isEqualTo(9);
    }

    @Test
    @DisplayName("여러 공동구매의 여러 주문을 한 번에 처리하고 각 공동구매의 재고가 주문 수만큼 복구된다")
    void multipleOrders_acrossGroupBuyings() {
        GroupBuying first = groupBuying(10);
        GroupBuying second = groupBuying(5);
        order(first, NOW.minusMinutes(1), OrderStatus.ORDER_CREATED);
        order(first, NOW.minusMinutes(2), OrderStatus.ORDER_CREATED);
        order(second, NOW.minusMinutes(3), OrderStatus.ORDER_CREATED);
        Order alive = order(second, NOW.plusMinutes(3), OrderStatus.ORDER_CREATED);

        int count = orderService.cancelExpiredOrders(NOW);

        assertThat(count).isEqualTo(3);
        assertThat(qtySoldOf(first)).isEqualTo(8);
        assertThat(qtySoldOf(second)).isEqualTo(4);
        assertThat(reload(alive).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
    }

    @Test
    @DisplayName("대상이 없으면 0을 반환한다")
    void noTargets_returnsZero() {
        groupBuying(10);

        assertThat(orderService.cancelExpiredOrders(NOW)).isZero();
    }

    @Test
    @DisplayName("결제가 진행 중(PENDING 결제 있음)인 만료 주문은 취소하지 않고 건너뛰며, 결제 없는 만료 주문만 취소한다")
    void paymentInProgress_isSkipped() {
        GroupBuying groupBuying = groupBuying(10);
        Order inProgress = order(groupBuying, NOW.minusMinutes(1), OrderStatus.ORDER_CREATED);
        Order plain = order(groupBuying, NOW.minusMinutes(1), OrderStatus.ORDER_CREATED);
        paymentRepository.save(Payment.builder().order(inProgress).amount(99000).requestedAt(NOW.minusMinutes(2))
                .pgProvider(PgProvider.LOSS_PAYMENTS).build());

        int count = orderService.cancelExpiredOrders(NOW);

        assertThat(count).isEqualTo(1);
        assertThat(reload(inProgress).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(reload(plain).getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(9);   // 건너뛴 주문의 재고는 복구하지 않는다
    }
}
