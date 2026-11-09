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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// 만료 배치의 처리 시간 측정(건별 트랜잭션의 대가). 측정 전용이라 환경변수가 있을 때만 실행한다.
//   RUN_PERF=true ./gradlew cleanTest test --tests '*ExpirationBatchTimingTest' -i
// 일부러 @Transactional을 붙이지 않는다(배치가 트랜잭션을 직접 여닫아야 하므로).
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_PERF", matches = "true")
class ExpirationBatchTimingTest {

    private static final int ORDERS = 500;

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

    @Test
    void measureBatchTime() {
        String key = UUID.randomUUID().toString().substring(0, 8);
        User sellerUser = userRepository.save(User.builder().email("s-" + key + "@abc.com").password("hashed").name("판매자").build());
        User buyer = userRepository.save(User.builder().email("b-" + key + "@abc.com").password("hashed").name("구매자").build());
        Seller seller = sellerRepository.save(Seller.builder().businessNum("BN-" + key).storeName("상점").user(sellerUser).build());
        Product product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        LocalDateTime now = LocalDateTime.now();
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(1)
                .qtyLimited(ORDERS * 2).priceGroupbuying(99000).discountRate(34.0)
                .startAt(now.minusDays(2)).endAt(now.plusDays(1)).build());
        ReflectionTestUtils.setField(groupBuying, "qtySold", ORDERS);
        groupBuyingRepository.save(groupBuying);
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < ORDERS; i++) {
            orders.add(Order.builder().user(buyer).groupBuying(groupBuying).deliveryAddress("서울").qty(1)
                    .unitPrice(99000).totalAmount(99000).createdAt(now.minusDays(1)).build());   // 모두 만료된 주문
        }
        orderRepository.saveAll(orders);

        long start = System.nanoTime();
        int cancelled = orderService.cancelExpiredOrders(LocalDateTime.now());
        long millis = (System.nanoTime() - start) / 1_000_000;

        int qtySold = groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
        System.out.println("[배치 시간] 만료 주문 " + ORDERS + "건 → 취소 " + cancelled + "건, " + millis + "ms, qtySold=" + qtySold);

        orderRepository.deleteAll(orderRepository.findAll().stream()
                .filter(o -> o.getGroupBuying().getGid().equals(groupBuying.getGid())).toList());
        groupBuyingRepository.deleteById(groupBuying.getGid());
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteById(buyer.getUid());
        userRepository.deleteById(sellerUser.getUid());
        assertThat(cancelled).isEqualTo(ORDERS);
        assertThat(qtySold).isZero();
    }
}
