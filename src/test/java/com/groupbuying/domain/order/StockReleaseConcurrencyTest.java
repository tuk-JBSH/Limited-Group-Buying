package com.groupbuying.domain.order;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.dto.OrderCreateRequest;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

// S8 동시성(2): 재고를 "되돌리는" 경로(취소, 만료 배치)가 주문 생성과 겹쳐도 qtySold가 맞는지 검증한다.
// 해제 경로에 잠금(주문 → 공동구매)을 넣기 전에는 B·A·C·C1이 실패했다(docs/troubleshooting/level_1.md Case 2).
// 잠금이 사라지면 다시 실패하므로 회귀 방지용으로 항상 실행한다.
//
// 일부러 @Transactional을 붙이지 않는다(스레드마다 자기 트랜잭션이어야 실제 경합이 생긴다).
@SpringBootTest
class StockReleaseConcurrencyTest {

    private static final int STOCK = 10;
    private static final int BUYERS = 20;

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
    private Seller seller;
    private Product product;
    private GroupBuying groupBuying;
    private final List<User> buyers = new ArrayList<>();

    @BeforeEach
    void setUp() {
        String key = UUID.randomUUID().toString().substring(0, 8);
        sellerUser = userRepository.save(User.builder().email("s-" + key + "@abc.com").password("hashed").name("판매자").build());
        seller = sellerRepository.save(Seller.builder().businessNum("BN-" + key).storeName("상점").user(sellerUser).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        LocalDateTime now = LocalDateTime.now();
        groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(1)
                .qtyLimited(STOCK).priceGroupbuying(99000).discountRate(34.0)
                .startAt(now.minusDays(1)).endAt(now.plusDays(1)).build());
        for (int i = 0; i < BUYERS; i++) {
            buyers.add(userRepository.save(User.builder().email("b" + i + "-" + key + "@abc.com")
                    .password("hashed").name("구매자" + i).build()));
        }
    }

    @AfterEach
    void tearDown() {
        orderRepository.deleteAll(ordersOfGroupBuying());
        groupBuyingRepository.deleteById(groupBuying.getGid());
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteAll(buyers);
        userRepository.deleteById(sellerUser.getUid());
    }

    private List<Order> ordersOfGroupBuying() {
        return orderRepository.findAll().stream()
                .filter(o -> o.getGroupBuying().getGid().equals(groupBuying.getGid())).toList();
    }

    private int qtySold() {
        return groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
    }

    private void setQtySold(int qtySold) {
        GroupBuying saved = groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow();
        ReflectionTestUtils.setField(saved, "qtySold", qtySold);
        groupBuyingRepository.save(saved);
    }

    // 이미 재고를 차감한 상태의 주문을 직접 만든다(상태 ORDER_CREATED, 생성 시각 createdAt).
    private Order existingOrder(User buyer, LocalDateTime createdAt) {
        return orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying)
                .deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000).createdAt(createdAt).build());
    }

    private long countByStatus(OrderStatus status) {
        return ordersOfGroupBuying().stream().filter(o -> o.getOrderStatus() == status).count();
    }

    // 모든 작업을 한꺼번에 출발시키고, 결과 라벨별 건수를 센다. 정상은 "OK", 비즈니스 예외는 에러 코드, 그 외는 원인 예외.
    private Map<String, Integer> runConcurrently(List<Supplier<String>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (Supplier<String> task : tasks) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return task.get();
            }));
        }
        ready.await();
        start.countDown();
        Map<String, Integer> summary = new TreeMap<>();
        for (Future<String> future : futures) {
            summary.merge(future.get(120, TimeUnit.SECONDS), 1, Integer::sum);
        }
        pool.shutdown();
        return summary;
    }

    private static String attempt(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (BusinessException e) {
            return e.getErrorCode().name();
        } catch (Exception e) {
            Throwable root = e;
            while (root.getCause() != null) {
                root = root.getCause();
            }
            return e.getClass().getSimpleName() + " <- " + root.getClass().getSimpleName();
        }
    }

    @Test
    @DisplayName("B. 서로 다른 주문 10건을 동시에 취소하면 qtySold는 10에서 0이 되어야 한다 (해제 경로 갱신 손실)")
    void concurrentCancels_mustRestoreAllStock() throws Exception {
        setQtySold(STOCK);
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < STOCK; i++) {
            orders.add(existingOrder(buyers.get(i), LocalDateTime.now()));
        }

        List<Supplier<String>> tasks = new ArrayList<>();
        for (int i = 0; i < STOCK; i++) {
            User buyer = buyers.get(i);
            Order order = orders.get(i);
            tasks.add(() -> attempt(() -> orderService.cancelOrder(buyer.getUid(), order.getOid())));
        }
        Map<String, Integer> result = runConcurrently(tasks);

        long cancelled = countByStatus(OrderStatus.CANCELLED);
        int qtySold = qtySold();
        String report = "[B 취소끼리] 취소 요청 " + STOCK + " → 결과=" + result + ", CANCELLED=" + cancelled + ", qtySold=" + qtySold + " (기대 0)";
        System.out.println("[동시성 관측] " + report);

        assertThat(result).as(report).containsOnlyKeys("OK");
        assertThat(cancelled).as(report).isEqualTo(STOCK);
        assertThat(qtySold).as("되돌려야 할 재고가 일부만 반영됐다(갱신 손실). " + report).isZero();
    }

    @Test
    @DisplayName("A. 주문 10건 취소와 새 주문 10건 생성이 겹쳐도 qtySold는 살아 있는 주문 수와 같아야 한다")
    void cancelsAndCreatesOverlap_stockMustMatchActiveOrders() throws Exception {
        setQtySold(STOCK);
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < STOCK; i++) {
            orders.add(existingOrder(buyers.get(i), LocalDateTime.now()));
        }

        List<Supplier<String>> tasks = new ArrayList<>();
        for (int i = 0; i < STOCK; i++) {
            User canceller = buyers.get(i);
            Order order = orders.get(i);
            tasks.add(() -> "취소:" + attempt(() -> orderService.cancelOrder(canceller.getUid(), order.getOid())));
        }
        for (int i = STOCK; i < BUYERS; i++) {
            User creator = buyers.get(i);
            OrderCreateRequest request = OrderCreateRequest.builder()
                    .gid(groupBuying.getGid()).qty(1).deliveryAddress("서울").build();
            tasks.add(() -> "생성:" + attempt(() -> orderService.createOrder(creator.getUid(), request)));
        }
        Map<String, Integer> result = runConcurrently(tasks);

        long active = countByStatus(OrderStatus.ORDER_CREATED) + countByStatus(OrderStatus.PAYMENT_COMPLETED);
        int qtySold = qtySold();
        String report = "[A 취소+생성] 결과=" + result + ", 살아있는 주문=" + active + ", qtySold=" + qtySold + " (기대: qtySold == 살아있는 주문, 재고 " + STOCK + " 이하)";
        System.out.println("[동시성 관측] " + report);

        assertThat(active).as("오버셀: 살아있는 주문이 재고를 넘었다. " + report).isLessThanOrEqualTo(STOCK);
        assertThat((long) qtySold).as("재고 카운터가 살아있는 주문 수와 다르다. " + report).isEqualTo(active);
        assertThat(result.keySet()).as("교착 등 예상 밖 실패. " + report)
                .allMatch(k -> k.equals("취소:OK") || k.equals("생성:OK") || k.equals("생성:OUT_OF_STOCK"));
        assertThat(result.get("취소:OK")).as(report).isEqualTo(STOCK);
    }

    @Test
    @DisplayName("C1. 같은 주문을 사용자가 동시에 20번 취소해도 정확히 한 번만 성공하고 재고는 한 번만 복구된다")
    void sameOrderCancelledConcurrently_succeedsExactlyOnce() throws Exception {
        setQtySold(2);   // 이 주문(1) + 다른 진행 중 주문(1)이 차감한 상태
        User owner = buyers.get(0);
        Order order = existingOrder(owner, LocalDateTime.now());

        List<Supplier<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            tasks.add(() -> attempt(() -> orderService.cancelOrder(owner.getUid(), order.getOid())));
        }
        Map<String, Integer> result = runConcurrently(tasks);

        int qtySold = qtySold();
        String report = "[C1 같은 주문 사용자 취소 20번] 결과=" + result + ", qtySold=" + qtySold + " (기대 1)";
        System.out.println("[동시성 관측] " + report);

        assertThat(result.get("OK")).as("이중 취소가 성공했다. " + report).isEqualTo(1);
        assertThat(result.keySet()).as("예상 밖 실패. " + report).containsOnly("OK", "ALREADY_PROCESSED_ORDER");
        assertThat(qtySold).as(report).isEqualTo(1);
    }

    @Test
    @DisplayName("C. 같은 주문을 사용자 취소 10번과 만료 배치 10번이 동시에 처리해도 정확히 한 번만 처리되어야 한다 (이중 처리)")
    void cancelAndExpirationOnSameOrder_mustProcessExactlyOnce() throws Exception {
        setQtySold(2);   // 이 주문(1) + 다른 진행 중 주문(1)이 차감한 상태
        User owner = buyers.get(0);
        Order expired = existingOrder(owner, LocalDateTime.now().minusDays(1));   // 이미 만료 기한이 지난 주문

        AtomicInteger batchProcessed = new AtomicInteger();
        List<Supplier<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> "사용자취소:" + attempt(() -> orderService.cancelOrder(owner.getUid(), expired.getOid())));
            tasks.add(() -> "배치:" + attempt(() -> batchProcessed.addAndGet(orderService.cancelExpiredOrders(LocalDateTime.now()))));
        }
        Map<String, Integer> result = runConcurrently(tasks);

        int userSuccess = result.getOrDefault("사용자취소:OK", 0);
        int totalProcessed = userSuccess + batchProcessed.get();
        int qtySold = qtySold();
        String report = "[C 취소 vs 배치, 같은 주문] 결과=" + result + ", 사용자취소 성공=" + userSuccess
                + ", 배치가 처리한 건수=" + batchProcessed.get() + ", 합계=" + totalProcessed + " (기대 1), qtySold=" + qtySold + " (기대 1)";
        System.out.println("[동시성 관측] " + report);

        assertThat(totalProcessed).as("같은 주문이 두 번 이상 처리됐다(이중 취소). " + report).isEqualTo(1);
        assertThat(qtySold).as("재고가 한 번만 복구돼야 한다. " + report).isEqualTo(1);
    }

    @Test
    @DisplayName("D. 만료 배치 10번이 겹쳐 돌고 새 주문 생성이 함께 일어나도, 만료 주문 10건은 각각 정확히 한 번만 취소되고 qtySold는 살아있는 주문 수와 같다")
    void expirationBatchesAndCreatesOverlap_stockMustMatchActiveOrders() throws Exception {
        setQtySold(STOCK);
        for (int i = 0; i < STOCK; i++) {
            existingOrder(buyers.get(i), LocalDateTime.now().minusDays(1));   // 모두 만료된 주문
        }

        AtomicInteger batchProcessed = new AtomicInteger();
        List<Supplier<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> "배치:" + attempt(() -> batchProcessed.addAndGet(orderService.cancelExpiredOrders(LocalDateTime.now()))));
        }
        for (int i = STOCK; i < BUYERS; i++) {
            User creator = buyers.get(i);
            OrderCreateRequest request = OrderCreateRequest.builder()
                    .gid(groupBuying.getGid()).qty(1).deliveryAddress("서울").build();
            tasks.add(() -> "생성:" + attempt(() -> orderService.createOrder(creator.getUid(), request)));
        }
        Map<String, Integer> result = runConcurrently(tasks);

        long active = countByStatus(OrderStatus.ORDER_CREATED) + countByStatus(OrderStatus.PAYMENT_COMPLETED);
        long cancelled = countByStatus(OrderStatus.CANCELLED);
        int qtySold = qtySold();
        String report = "[D 배치 겹침 + 생성] 결과=" + result + ", 배치가 취소한 합계=" + batchProcessed.get() + " (기대 " + STOCK + ")"
                + ", CANCELLED=" + cancelled + ", 살아있는 주문=" + active + ", qtySold=" + qtySold + " (기대: qtySold == 살아있는 주문)";
        System.out.println("[동시성 관측] " + report);

        assertThat(batchProcessed.get()).as("만료 주문이 정확히 한 번씩 취소되지 않았다. " + report).isEqualTo(STOCK);
        assertThat(cancelled).as(report).isEqualTo(STOCK);
        assertThat(active).as("오버셀. " + report).isLessThanOrEqualTo(STOCK);
        assertThat((long) qtySold).as("재고 카운터가 살아있는 주문 수와 다르다. " + report).isEqualTo(active);
        assertThat(result.keySet()).as("교착 등 예상 밖 실패. " + report)
                .allMatch(k -> k.equals("배치:OK") || k.equals("생성:OK") || k.equals("생성:OUT_OF_STOCK"));
    }
}
