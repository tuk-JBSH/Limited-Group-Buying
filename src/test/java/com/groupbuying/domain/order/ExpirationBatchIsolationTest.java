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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// 만료 배치는 주문 한 건당 한 트랜잭션이다: 한 건이 실패해도 앞뒤 주문의 취소·재고 복구는 커밋된다.
// 이 클래스는 일부러 @Transactional을 붙이지 않는다. 테스트 전체가 한 트랜잭션이면 배치 안의 건별 트랜잭션이
// 거기에 합류해서 "실패한 건 때문에 전체가 롤백되는지"를 구분할 수 없다. 만든 데이터는 직접 지운다.
@SpringBootTest
class ExpirationBatchIsolationTest {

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

    private User sellerUser;
    private User buyer;
    private Seller seller;
    private Product product;
    private GroupBuying groupBuying;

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
                .priceGroupbuying(99000).discountRate(34.0).startAt(now.minusDays(2)).endAt(now.plusDays(1)).build();
        ReflectionTestUtils.setField(groupBuying, "qtySold", 2);
        groupBuying = groupBuyingRepository.save(groupBuying);
    }

    @AfterEach
    void tearDown() {
        orderRepository.deleteAll(orderRepository.findAll().stream()
                .filter(o -> o.getGroupBuying().getGid().equals(groupBuying.getGid())).toList());
        groupBuyingRepository.deleteById(groupBuying.getGid());
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteById(buyer.getUid());
        userRepository.deleteById(sellerUser.getUid());
    }

    private Order expiredOrder(int qty) {
        return orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying).deliveryAddress("서울").qty(qty)
                .unitPrice(99000).totalAmount(99000 * qty).createdAt(LocalDateTime.now().minusDays(1)).build());
    }

    @Test
    @DisplayName("한 건의 재고 복구가 실패(복구 수량 > 판매 수량)해도 앞뒤 만료 주문은 취소·복구가 커밋되고, 실패한 주문은 그대로 남는다")
    void oneFailure_doesNotRollBackOthers() {
        Order first = expiredOrder(1);
        Order poisoned = expiredOrder(5);   // qtySold(2)보다 커서 releaseStock이 IllegalStateException을 던진다
        Order last = expiredOrder(1);

        int cancelled = orderService.cancelExpiredOrders(LocalDateTime.now());

        assertThat(cancelled).isEqualTo(2);
        assertThat(orderRepository.findById(first.getOid()).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(orderRepository.findById(last.getOid()).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        Order failed = orderRepository.findById(poisoned.getOid()).orElseThrow();
        assertThat(failed.getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);   // 실패한 건은 자기 트랜잭션만 롤백
        assertThat(failed.getCancelledAt()).isNull();
        assertThat(groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold()).isZero();
    }
}
