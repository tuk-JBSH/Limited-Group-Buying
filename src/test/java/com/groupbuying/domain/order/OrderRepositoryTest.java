package com.groupbuying.domain.order;

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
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
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

// 진행 중 주문 조회(사용자 + 공동구매 + 상태)의 조건을 조합별로 검증한다.
@SpringBootTest
@Transactional
class OrderRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 21, 12, 0, 0);
    private static final List<OrderStatus> ACTIVE = List.of(OrderStatus.ORDER_CREATED, OrderStatus.PAYMENT_COMPLETED);

    @Autowired
    private EntityManager entityManager;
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

    private User buyer;
    private User other;
    private GroupBuying gb;
    private GroupBuying otherGb;

    @BeforeEach
    void setUp() {
        User sellerUser = userRepository.save(User.builder().email("s@abc.com").password("hashed").name("판매자").build());
        buyer = userRepository.save(User.builder().email("b@abc.com").password("hashed").name("구매자").build());
        other = userRepository.save(User.builder().email("o@abc.com").password("hashed").name("다른사람").build());
        Seller seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        Product product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        gb = saveGroupBuying(seller, product, 1);
        otherGb = saveGroupBuying(seller, product, 2);
    }

    private GroupBuying saveGroupBuying(Seller seller, Product product, int round) {
        return groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(round)
                .qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(NOW.minusHours(1)).endAt(NOW.plusHours(1)).build());
    }

    private Order saveOrder(User user, GroupBuying groupBuying, OrderStatus status) {
        Order order = orderRepository.save(Order.builder().user(user).groupBuying(groupBuying)
                .deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000).createdAt(NOW).build());
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private Optional<Order> find(User user, GroupBuying groupBuying) {
        return orderRepository.findActiveOrder(user.getUid(), groupBuying.getGid(), ACTIVE);
    }

    @Test
    @DisplayName("ORDER_CREATED 주문은 진행 중으로 조회된다")
    void find_orderCreated() {
        Order saved = saveOrder(buyer, gb, OrderStatus.ORDER_CREATED);

        assertThat(find(buyer, gb)).map(Order::getOid).contains(saved.getOid());
    }

    @Test
    @DisplayName("PAYMENT_COMPLETED 주문도 진행 중으로 조회된다")
    void find_paymentCompleted() {
        Order saved = saveOrder(buyer, gb, OrderStatus.PAYMENT_COMPLETED);

        assertThat(find(buyer, gb)).map(Order::getOid).contains(saved.getOid());
    }

    @Test
    @DisplayName("CANCELLED 주문은 조회되지 않는다 (취소 후 재주문 가능)")
    void find_cancelled_isEmpty() {
        saveOrder(buyer, gb, OrderStatus.CANCELLED);

        assertThat(find(buyer, gb)).isEmpty();
    }

    @Test
    @DisplayName("취소된 주문과 진행 중 주문이 함께 있으면 진행 중 주문만 조회된다")
    void find_mixed_returnsOnlyActive() {
        saveOrder(buyer, gb, OrderStatus.CANCELLED);
        Order active = saveOrder(buyer, gb, OrderStatus.ORDER_CREATED);

        assertThat(find(buyer, gb)).map(Order::getOid).contains(active.getOid());
    }

    @Test
    @DisplayName("다른 사용자의 진행 중 주문은 조회되지 않는다")
    void find_otherUser_isEmpty() {
        saveOrder(other, gb, OrderStatus.ORDER_CREATED);

        assertThat(find(buyer, gb)).isEmpty();
    }

    @Test
    @DisplayName("같은 사용자의 다른 공동구매 주문은 조회되지 않는다")
    void find_otherGroupBuying_isEmpty() {
        saveOrder(buyer, otherGb, OrderStatus.ORDER_CREATED);

        assertThat(find(buyer, gb)).isEmpty();
    }

    @Test
    @DisplayName("주문이 없으면 빈 결과")
    void find_none_isEmpty() {
        assertThat(find(buyer, gb)).isEmpty();
    }

    @Test
    @DisplayName("주문 저장 후 DB에서 다시 읽어도 만료 시각과 상태가 유지된다")
    void saved_order_roundTrip() {
        Order saved = saveOrder(buyer, gb, OrderStatus.ORDER_CREATED);
        entityManager.flush();
        entityManager.clear();   // 영속성 컨텍스트를 비워 DB에서 실제로 다시 읽게 한다

        Order found = find(buyer, gb).orElseThrow();

        assertThat(found.getExpiresAt()).isEqualTo(NOW.plusMinutes(5));
        assertThat(found.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(found.getGroupBuying().getGid()).isEqualTo(gb.getGid());
        assertThat(found.getOid()).isEqualTo(saved.getOid());
    }

    // 만료 주문 id 조회: expiresAt = createdAt + 5분
    private Order saveOrderExpiringAt(LocalDateTime expiresAt, OrderStatus status) {
        Order order = orderRepository.save(Order.builder().user(buyer).groupBuying(gb)
                .deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000).createdAt(expiresAt.minusMinutes(5)).build());
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    @Test
    @DisplayName("만료 주문 id 조회: ORDER_CREATED이고 expiresAt <= now인 주문의 oid만 돌려준다 (경계 포함, 다른 상태 제외)")
    void findOidInExpiredOrders_filtersByStatusAndExpiry() {
        Order expired = saveOrderExpiringAt(NOW.minusMinutes(1), OrderStatus.ORDER_CREATED);
        Order atBoundary = saveOrderExpiringAt(NOW, OrderStatus.ORDER_CREATED);                 // 만료 시각 정각은 대상
        Order notYet = saveOrderExpiringAt(NOW.plusSeconds(1), OrderStatus.ORDER_CREATED);      // 아직 만료 전
        Order cancelled = saveOrderExpiringAt(NOW.minusMinutes(1), OrderStatus.CANCELLED);      // 이미 취소
        Order paid = saveOrderExpiringAt(NOW.minusMinutes(1), OrderStatus.PAYMENT_COMPLETED);   // 결제 완료
        entityManager.flush();
        entityManager.clear();

        List<Long> oids = orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, NOW);

        assertThat(oids).containsExactlyInAnyOrder(expired.getOid(), atBoundary.getOid());
        assertThat(oids).doesNotContain(notYet.getOid(), cancelled.getOid(), paid.getOid());
    }

    @Test
    @DisplayName("만료 주문 id 조회: 만료된 주문이 없으면 빈 목록")
    void findOidInExpiredOrders_noneExpired_returnsEmpty() {
        saveOrderExpiringAt(NOW.plusMinutes(1), OrderStatus.ORDER_CREATED);
        entityManager.flush();
        entityManager.clear();

        assertThat(orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, NOW)).isEmpty();
    }

    @Test
    @DisplayName("findAllByOids: 입력 순서와 상관없이 oid 오름차순으로 돌려주고, 목록에 없는 주문은 포함하지 않는다(일괄 잠금 순서 고정)")
    void findAllByOids_ascendingByOid_onlyRequested() {
        Order first = saveOrder(buyer, gb, OrderStatus.ORDER_CREATED);
        Order second = saveOrder(buyer, gb, OrderStatus.ORDER_CREATED);
        Order third = saveOrder(buyer, gb, OrderStatus.ORDER_CREATED);
        saveOrder(other, gb, OrderStatus.ORDER_CREATED);   // 요청하지 않은 주문
        entityManager.flush();
        entityManager.clear();

        List<Order> found = orderRepository.findAllByOids(List.of(third.getOid(), first.getOid(), second.getOid()));

        assertThat(found).extracting(Order::getOid).containsExactly(first.getOid(), second.getOid(), third.getOid());
    }
}
