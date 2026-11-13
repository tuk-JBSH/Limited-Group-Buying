package com.groupbuying.domain.order;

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

// 만료 배치의 묶음 크기별 비교(측정 전용, 환경변수가 있을 때만 실행). 묶음 크기는 OrderService.BATCH_SIZE를 바꿔 가며 쓴다.
//   RUN_PERF=true ./gradlew cleanTest test --tests '*ExpirationBatchContentionTest' -i
// 1단계: 경합 없이 만료 주문 2,000건 처리 시간.
// 2단계: 같은 규모의 만료 주문을 처리하는 동안, 같은 공동구매에 대한 주문 생성(스레드 2개)과
//        만료 주문을 직접 취소하는 요청(스레드 1개)을 계속 보내 지연을 잰다.
// 일부러 @Transactional을 붙이지 않는다(배치가 트랜잭션을 직접 여닫아야 하므로).
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_PERF", matches = "true")
class ExpirationBatchContentionTest {

    private static final int EXPIRED = 2000;
    private static final int CREATOR_USERS = 600;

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

    private record Sample(long micros, boolean ok) {
    }

    private GroupBuying newGroupBuying(Seller seller, Product product, int round, int qtySold) {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying gb = GroupBuying.builder().seller(seller).product(product).round(round).qtyLimited(100_000)
                .priceGroupbuying(99000).discountRate(34.0).startAt(now.minusDays(2)).endAt(now.plusDays(1)).build();
        ReflectionTestUtils.setField(gb, "qtySold", qtySold);
        return groupBuyingRepository.save(gb);
    }

    private List<Long> saveExpiredOrders(User buyer, GroupBuying gb, int count) {
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            orders.add(Order.builder().user(buyer).groupBuying(gb).deliveryAddress("서울").qty(1)
                    .unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now().minusDays(1)).build());
        }
        return orderRepository.saveAll(orders).stream().map(Order::getOid).toList();
    }

    private static String stats(List<Sample> samples) {
        if (samples.isEmpty()) return "0건";
        List<Long> v = samples.stream().map(Sample::micros).sorted().toList();
        return v.size() + "건 p50 " + v.get(v.size() / 2) / 1000.0 + "ms, p95 " + v.get((int) (v.size() * 0.95)) / 1000.0
                + "ms, max " + v.get(v.size() - 1) / 1000.0 + "ms";
    }

    @Test
    void measure() throws Exception {
        int batchSize = (int) ReflectionTestUtils.getField(OrderService.class, "BATCH_SIZE");
        String key = UUID.randomUUID().toString().substring(0, 8);
        User sellerUser = userRepository.save(User.builder().email("s-" + key + "@abc.com").password("hashed").name("판매자").build());
        User buyer = userRepository.save(User.builder().email("b-" + key + "@abc.com").password("hashed").name("구매자").build());
        Seller seller = sellerRepository.save(Seller.builder().businessNum("BN-" + key).storeName("상점").user(sellerUser).build());
        Product product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        List<User> creators = new ArrayList<>();
        for (int i = 0; i < CREATOR_USERS; i++) {
            creators.add(User.builder().email("c" + i + "-" + key + "@abc.com").password("hashed").name("생성자").build());
        }
        creators = userRepository.saveAll(creators);

        // 예열: JVM·커넥션 풀·SQL 준비가 측정에 섞이지 않게 먼저 한 번 돌린다(500건, 결과는 버림)
        GroupBuying warmGb = newGroupBuying(seller, product, 3, 500);
        saveExpiredOrders(buyer, warmGb, 500);
        orderService.cancelExpiredOrders(LocalDateTime.now());

        // 1단계: 경합 없음
        GroupBuying quietGb = newGroupBuying(seller, product, 1, EXPIRED);
        saveExpiredOrders(buyer, quietGb, EXPIRED);
        long q0 = System.nanoTime();
        int quietCancelled = orderService.cancelExpiredOrders(LocalDateTime.now());
        long quietMs = (System.nanoTime() - q0) / 1_000_000;

        // 2단계: 경합
        GroupBuying hotGb = newGroupBuying(seller, product, 2, EXPIRED);
        List<Long> oids = saveExpiredOrders(buyer, hotGb, EXPIRED);
        AtomicBoolean done = new AtomicBoolean(false);
        ConcurrentLinkedQueue<Sample> creates = new ConcurrentLinkedQueue<>();
        ConcurrentLinkedQueue<Sample> cancels = new ConcurrentLinkedQueue<>();
        AtomicInteger userCursor = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < 2; t++) {
            List<User> mine = creators.subList(t * (CREATOR_USERS / 2), (t + 1) * (CREATOR_USERS / 2));
            futures.add(pool.submit(() -> {
                for (User u : mine) {
                    if (done.get()) break;
                    long s = System.nanoTime();
                    boolean ok = true;
                    try {
                        orderService.createOrder(u.getUid(), OrderCreateRequest.builder().gid(hotGb.getGid()).qty(1).deliveryAddress("서울").build());
                    } catch (RuntimeException e) {
                        ok = false;
                    }
                    creates.add(new Sample((System.nanoTime() - s) / 1000, ok));
                    userCursor.incrementAndGet();
                    sleep(3);
                }
            }));
        }
        futures.add(pool.submit(() -> {
            Random random = new Random(42);
            while (!done.get()) {
                Long oid = oids.get(random.nextInt(oids.size()));
                long s = System.nanoTime();
                boolean ok = true;
                try {
                    orderService.cancelOrder(buyer.getUid(), oid);
                } catch (RuntimeException e) {
                    ok = false;   // 이미 배치가 취소한 주문 등
                }
                cancels.add(new Sample((System.nanoTime() - s) / 1000, ok));
                sleep(3);
            }
        }));
        sleep(300);   // 경합 스레드가 먼저 돌고 있게 한다
        long c0 = System.nanoTime();
        int hotCancelled = orderService.cancelExpiredOrders(LocalDateTime.now());
        long hotMs = (System.nanoTime() - c0) / 1_000_000;
        done.set(true);
        for (Future<?> f : futures) f.get();
        pool.shutdown();

        List<Sample> cancelOk = cancels.stream().filter(Sample::ok).toList();
        long cancelOver50ms = cancels.stream().filter(x -> x.micros() > 50_000).count();
        System.out.println("[묶음 크기 " + batchSize + "] 무경합 " + EXPIRED + "건 " + quietMs + "ms(취소 " + quietCancelled + "건) / 경합 "
                + hotMs + "ms(배치 취소 " + hotCancelled + "건)");
        System.out.println("[묶음 크기 " + batchSize + "] 경합 중 주문 생성 " + stats(new ArrayList<>(creates)) + ", 성공 "
                + creates.stream().filter(Sample::ok).count());
        System.out.println("[묶음 크기 " + batchSize + "] 경합 중 사용자 취소(전체 시도) " + stats(new ArrayList<>(cancels))
                + ", 성공 " + cancelOk.size() + ", 50ms 초과 " + cancelOver50ms);

        // 정리
        List<Long> gids = List.of(warmGb.getGid(), quietGb.getGid(), hotGb.getGid());
        orderRepository.deleteAll(orderRepository.findAll().stream().filter(o -> gids.contains(o.getGroupBuying().getGid())).toList());
        groupBuyingRepository.deleteAllById(gids);
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteAll(creators);
        userRepository.deleteById(buyer.getUid());
        userRepository.deleteById(sellerUser.getUid());
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
