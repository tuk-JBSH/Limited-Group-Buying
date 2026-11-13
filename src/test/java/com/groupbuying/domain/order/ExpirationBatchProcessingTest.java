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
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// 만료 배치의 묶음 처리를 실제 MySQL로 검증한다(묶음 경계, 합산 복구, 결제 진행 중 건너뜀, 쿼리 수).
// 배치가 트랜잭션을 직접 여닫으므로 @Transactional을 붙이지 않고, 만든 데이터는 직접 지운다.
@SpringBootTest
class ExpirationBatchProcessingTest {

    @Autowired
    private OrderService orderService;
    @Autowired
    private ExpiredOrderCanceller canceller;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private GroupBuyingRepository groupBuyingRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private User sellerUser;
    private User buyer;
    private Seller seller;
    private Product product;
    private final List<GroupBuying> groupBuyings = new ArrayList<>();

    @BeforeEach
    void setUp() {
        String key = UUID.randomUUID().toString().substring(0, 8);
        sellerUser = userRepository.save(User.builder().email("s-" + key + "@abc.com").password("hashed").name("판매자").build());
        buyer = userRepository.save(User.builder().email("b-" + key + "@abc.com").password("hashed").name("구매자").build());
        seller = sellerRepository.save(Seller.builder().businessNum("BN-" + key).storeName("상점").user(sellerUser).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
    }

    @AfterEach
    void tearDown() {
        List<Long> gids = groupBuyings.stream().map(GroupBuying::getGid).toList();
        List<Order> orders = orderRepository.findAll().stream().filter(o -> gids.contains(o.getGroupBuying().getGid())).toList();
        paymentRepository.deleteAll(paymentRepository.findAll().stream()
                .filter(p -> orders.stream().anyMatch(o -> o.getOid().equals(p.getOrder().getOid()))).toList());
        orderRepository.deleteAll(orders);
        groupBuyingRepository.deleteAllById(gids);
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteById(buyer.getUid());
        userRepository.deleteById(sellerUser.getUid());
    }

    private GroupBuying groupBuying(int round, int qtySold) {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying gb = GroupBuying.builder().seller(seller).product(product).round(round).qtyLimited(5000)
                .priceGroupbuying(99000).discountRate(34.0).startAt(now.minusDays(2)).endAt(now.plusDays(1)).build();
        ReflectionTestUtils.setField(gb, "qtySold", qtySold);
        gb = groupBuyingRepository.save(gb);
        groupBuyings.add(gb);
        return gb;
    }

    private Order expiredOrder(GroupBuying gb, int qty) {
        return Order.builder().user(buyer).groupBuying(gb).deliveryAddress("서울").qty(qty)
                .unitPrice(99000).totalAmount(99000 * qty).createdAt(LocalDateTime.now().minusDays(1)).build();   // 만료됨
    }

    private List<Order> saveExpiredOrders(GroupBuying gb, int count, int qty) {
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            orders.add(expiredOrder(gb, qty));
        }
        return orderRepository.saveAll(orders);
    }

    private int qtySold(GroupBuying gb) {
        return groupBuyingRepository.findById(gb.getGid()).orElseThrow().getQtySold();
    }

    private long countByStatus(List<Order> orders, OrderStatus status) {
        return orders.stream().filter(o -> orderRepository.findById(o.getOid()).orElseThrow().getOrderStatus() == status).count();
    }

    @Test
    @DisplayName("묶음 경계: 101건(100+1)과 250건(100+100+50)을 모두 취소하고, 재고는 수량 합계만큼 복구된다")
    void cancelsAcrossBatchBoundaries() {
        GroupBuying gb101 = groupBuying(1, 202);
        List<Order> orders101 = saveExpiredOrders(gb101, 101, 2);   // 수량 2씩
        GroupBuying gb250 = groupBuying(2, 250);
        List<Order> orders250 = saveExpiredOrders(gb250, 250, 1);

        int cancelled = orderService.cancelExpiredOrders(LocalDateTime.now());

        assertThat(cancelled).isEqualTo(351);
        assertThat(countByStatus(orders101, OrderStatus.CANCELLED)).isEqualTo(101);
        assertThat(countByStatus(orders250, OrderStatus.CANCELLED)).isEqualTo(250);
        assertThat(qtySold(gb101)).isZero();
        assertThat(qtySold(gb250)).isZero();
    }

    @Test
    @DisplayName("결제가 진행 중(PENDING)인 주문은 건너뛰고, 나머지만 취소하며 그 수량만큼만 복구한다")
    void skipsOrdersWithPaymentInProgress() {
        GroupBuying gb = groupBuying(1, 10);
        List<Order> orders = saveExpiredOrders(gb, 10, 1);
        Order inProgress = orders.get(3);
        paymentRepository.save(Payment.builder().order(inProgress).amount(99000).requestedAt(LocalDateTime.now())
                .pgProvider(PgProvider.LOSS_PAYMENTS).build());

        int cancelled = orderService.cancelExpiredOrders(LocalDateTime.now());

        assertThat(cancelled).isEqualTo(9);
        assertThat(orderRepository.findById(inProgress.getOid()).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(qtySold(gb)).isEqualTo(1);   // 진행 중인 한 건의 수량만 남는다
    }

    @Test
    @DisplayName("공동구매가 여러 개여도 각각 자기 수량만큼 복구된다")
    void releasesPerGroupBuying() {
        GroupBuying a = groupBuying(1, 7);
        GroupBuying b = groupBuying(2, 5);
        saveExpiredOrders(a, 7, 1);
        saveExpiredOrders(b, 1, 5);

        int cancelled = orderService.cancelExpiredOrders(LocalDateTime.now());

        assertThat(cancelled).isEqualTo(8);
        assertThat(qtySold(a)).isZero();
        assertThat(qtySold(b)).isZero();
    }

    @Test
    @DisplayName("한 묶음(100건, 공동구매 1개)의 SQL은 건수에 비례하지 않는다: 일괄 조회 2번 + 주문 UPDATE 100번 + 재고 UPDATE 1번")
    void batchQueryCountIsBounded() {
        GroupBuying gb = groupBuying(1, 100);
        List<Long> oids = saveExpiredOrders(gb, 100, 1).stream().map(Order::getOid).toList();
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        int cancelled = canceller.cancelBatchIfExpired(oids, LocalDateTime.now());

        assertThat(cancelled).isEqualTo(100);
        // 이전 구조는 주문마다 잠금 조회 + 결제 확인 + 주문 UPDATE + 재고 UPDATE로 약 400번이었다
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(105);
        statistics.setStatisticsEnabled(false);
    }

    @Test
    @DisplayName("묶음 안에 복구할 수 없는 주문이 있으면(수량 > 판매 수량) 그 묶음만 건별로 재시도되어 나머지는 취소된다")
    void failedBatchFallsBackToOneByOne() {
        GroupBuying gb = groupBuying(1, 2);
        List<Order> good = saveExpiredOrders(gb, 2, 1);
        Order poisoned = orderRepository.save(expiredOrder(gb, 5));   // qtySold(2)보다 커서 복구가 0행

        int cancelled = orderService.cancelExpiredOrders(LocalDateTime.now());

        assertThat(cancelled).isEqualTo(2);
        assertThat(countByStatus(good, OrderStatus.CANCELLED)).isEqualTo(2);
        assertThat(orderRepository.findById(poisoned.getOid()).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(qtySold(gb)).isZero();
    }
}
