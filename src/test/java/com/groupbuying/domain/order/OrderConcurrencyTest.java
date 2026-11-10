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
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

// S8 동시성: 재고 10개짜리 공동구매에 서로 다른 사용자 100명이 동시에 주문한다.
// 기대: 주문은 정확히 10건만 생기고, 나머지 90건은 OUT_OF_STOCK이며, qtySold == 주문 건수.
//
// 재고 행에 비관적 락(PESSIMISTIC_WRITE)을 걸기 전에는 이 테스트가 실패했다(오버셀·교착 관측: docs/troubleshooting/level_1.md Case 1).
// 락이 사라지면 다시 실패하므로 회귀 방지용으로 항상 실행한다.
//
// 일부러 @Transactional을 붙이지 않는다: 각 스레드가 자기 트랜잭션을 가져야 실제 경합이 생기고,
// 테스트 트랜잭션 하나로 묶으면 모든 스레드가 같은 데이터를 보지 않는다.
@SpringBootTest
class OrderConcurrencyTest {

    private static final int THREADS = 100;
    private static final int STOCK = 10;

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
        for (int i = 0; i < THREADS; i++) {
            buyers.add(userRepository.save(User.builder().email("b" + i + "-" + key + "@abc.com")
                    .password("hashed").name("구매자" + i).build()));
        }
    }

    @AfterEach
    void tearDown() {
        orderRepository.deleteAll(orderRepository.findAll().stream()
                .filter(o -> o.getGroupBuying().getGid().equals(groupBuying.getGid())).toList());
        groupBuyingRepository.deleteById(groupBuying.getGid());
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteAll(buyers);
        userRepository.deleteById(sellerUser.getUid());
    }

    @Test
    @DisplayName("재고 10개에 100명이 동시에 주문해도 주문은 10건, qtySold는 10이어야 한다")
    void concurrentOrders_mustNotOversell() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();

        List<Future<?>> futures = new ArrayList<>();
        for (User buyer : buyers) {
            futures.add(pool.submit(() -> {
                OrderCreateRequest request = OrderCreateRequest.builder()
                        .gid(groupBuying.getGid()).qty(1).deliveryAddress("서울").build();
                ready.countDown();
                try {
                    start.await();
                    orderService.createOrder(buyer.getUid(), request);
                    success.incrementAndGet();
                } catch (BusinessException e) {
                    failures.computeIfAbsent(e.getErrorCode().name(), k -> new AtomicInteger()).incrementAndGet();
                } catch (Exception e) {
                    Throwable root = e;
                    while (root.getCause() != null) {
                        root = root.getCause();
                    }
                    String key = e.getClass().getSimpleName() + " <- " + root.getClass().getSimpleName() + ": " + root.getMessage();
                    failures.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
                }
            }));
        }
        ready.await();     // 모든 스레드가 준비될 때까지 기다렸다가
        start.countDown(); // 한꺼번에 출발시켜 경합을 최대화한다
        for (Future<?> future : futures) {
            future.get(120, TimeUnit.SECONDS);
        }
        pool.shutdown();

        long orderCount = orderRepository.findAll().stream()
                .filter(o -> o.getGroupBuying().getGid().equals(groupBuying.getGid())).count();
        int qtySold = groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
        Map<String, Integer> failureSummary = new TreeMap<>();
        failures.forEach((k, v) -> failureSummary.put(k, v.get()));

        String report = "재고=" + STOCK + ", 스레드=" + THREADS + " → 성공=" + success.get()
                + ", 저장된 주문=" + orderCount + ", qtySold=" + qtySold + ", 실패=" + failureSummary;
        System.out.println("[동시성 관측] " + report);

        assertThat(orderCount).as("오버셀: 저장된 주문이 재고를 넘었다. " + report).isLessThanOrEqualTo(STOCK);
        assertThat((long) qtySold).as("재고 카운터가 실제 주문 건수와 다르다(갱신 손실). " + report).isEqualTo(orderCount);
        assertThat(success.get()).as("성공 응답 수와 저장된 주문 수가 다르다. " + report).isEqualTo((int) orderCount);
        assertThat(orderCount).as("재고가 남았는데 팔리지 않았다(과소 판매). " + report).isEqualTo(STOCK);
        assertThat(failureSummary).as("재고 부족 외의 실패가 있다(교착 등). " + report)
                .containsOnlyKeys("OUT_OF_STOCK");
        assertThat(failureSummary.get("OUT_OF_STOCK")).as(report).isEqualTo(THREADS - STOCK);
    }

    // 수정 전에는 실패하는 테스트(현재 구현은 같은 사용자의 동시 중복 주문을 막지 못한다). 고친 뒤 이 조건을 푼다.
    @EnabledIfEnvironmentVariable(named = "RUN_CONCURRENCY", matches = "true")
    @Test
    @DisplayName("같은 사용자가 같은 공동구매에 동시에 20번 주문해도 주문은 1건(201 한 번, 나머지는 기존 주문 200)이고 재고는 1만 차감된다")
    void sameUserDuplicateRequests_createOnlyOneOrder() throws Exception {
        User buyer = buyers.get(0);
        int requests = 20;
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        CountDownLatch ready = new CountDownLatch(requests);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger created = new AtomicInteger();
        AtomicInteger existing = new AtomicInteger();
        Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < requests; i++) {
            futures.add(pool.submit(() -> {
                OrderCreateRequest request = OrderCreateRequest.builder()
                        .gid(groupBuying.getGid()).qty(1).deliveryAddress("서울").build();
                ready.countDown();
                try {
                    start.await();
                    if (orderService.createOrder(buyer.getUid(), request).isCreated()) {
                        created.incrementAndGet();
                    } else {
                        existing.incrementAndGet();
                    }
                } catch (Exception e) {
                    Throwable root = e;
                    while (root.getCause() != null) {
                        root = root.getCause();
                    }
                    String key = e instanceof BusinessException be ? be.getErrorCode().name()
                            : e.getClass().getSimpleName() + " <- " + root.getClass().getSimpleName();
                    failures.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
                }
            }));
        }
        ready.await();
        start.countDown();
        for (Future<?> future : futures) {
            future.get(120, TimeUnit.SECONDS);
        }
        pool.shutdown();

        long orderCount = orderRepository.findAll().stream()
                .filter(o -> o.getGroupBuying().getGid().equals(groupBuying.getGid())).count();
        int qtySold = groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
        Map<String, Integer> failureSummary = new TreeMap<>();
        failures.forEach((k, v) -> failureSummary.put(k, v.get()));
        String report = "[같은 사용자 동시 중복 " + requests + "] 201=" + created.get() + ", 200(기존 주문)=" + existing.get()
                + ", 실패=" + failureSummary + ", 저장된 주문=" + orderCount + " (기대 1), qtySold=" + qtySold + " (기대 1)";
        System.out.println("[동시성 관측] " + report);

        assertThat(failureSummary).as(report).isEmpty();
        assertThat(created.get()).as("같은 사용자에게 주문이 두 번 이상 만들어졌다. " + report).isEqualTo(1);
        assertThat(existing.get()).as(report).isEqualTo(requests - 1);
        assertThat(orderCount).as(report).isEqualTo(1);
        assertThat(qtySold).as("중복 주문이 재고를 이중으로 차감했다. " + report).isEqualTo(1);
    }
}
