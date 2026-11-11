package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.PgServiceUnavailableException;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.order.OrderService;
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
import org.springframework.test.util.ReflectionTestUtils;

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
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;

// S8 동시성(3): 결제 경로의 경합을 관측한다.
//  P1. 같은 주문에 동시 결제 요청 → PG를 한 번만 호출하고 성공 결제는 한 건이어야 한다.
//  P2. PG 실패 보상(주문 취소 + 재고 복구)이 겹쳐도 재고가 모두 복구되어야 한다.
//  P3. 결제 중에 같은 주문을 사용자가 취소해도, 주문은 "결제 완료"와 "취소" 중 하나로만 끝나야 한다.
// PG는 실제 지연을 흉내 내려고 약간 기다린다(결제 진행 중인 구간을 만들어 경합을 드러낸다).
// 결제 경로에 잠금(주문 → 공동구매)을 넣기 전에는 P1·P2·P3가 모두 실패했다(docs/troubleshooting/level_1.md Case 3).
// 잠금이 사라지면 다시 실패하므로 회귀 방지용으로 항상 실행한다.
// 일부러 @Transactional을 붙이지 않는다(스레드마다 자기 트랜잭션이어야 실제 경합이 생긴다).
@SpringBootTest
class PaymentConcurrencyTest {

    private static final int PG_LATENCY_MS = 50;
    private static final int AMOUNT = 99000;

    @Autowired
    private PaymentService paymentService;
    @Autowired
    private OrderService orderService;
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
    @MockitoBean
    private PaymentGateway paymentGateway;

    private User sellerUser;
    private Seller seller;
    private Product product;
    private GroupBuying groupBuying;
    private final List<User> buyers = new ArrayList<>();
    private final AtomicInteger pgCalls = new AtomicInteger();

    @BeforeEach
    void setUp() {
        String key = UUID.randomUUID().toString().substring(0, 8);
        sellerUser = userRepository.save(User.builder().email("s-" + key + "@abc.com").password("hashed").name("판매자").build());
        seller = sellerRepository.save(Seller.builder().businessNum("BN-" + key).storeName("상점").user(sellerUser).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        LocalDateTime now = LocalDateTime.now();
        groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(1)
                .qtyLimited(100).priceGroupbuying(AMOUNT).discountRate(34.0)
                .startAt(now.minusDays(1)).endAt(now.plusDays(1)).build());
        for (int i = 0; i < 20; i++) {
            buyers.add(userRepository.save(User.builder().email("b" + i + "-" + key + "@abc.com")
                    .password("hashed").name("구매자" + i).build()));
        }
        pgCalls.set(0);
    }

    @AfterEach
    void tearDown() {
        List<Order> orders = ordersOfGroupBuying();
        paymentRepository.deleteAll(paymentRepository.findAll().stream()
                .filter(p -> orders.stream().anyMatch(o -> o.getOid().equals(p.getOrder().getOid()))).toList());
        orderRepository.deleteAll(orders);
        groupBuyingRepository.deleteById(groupBuying.getGid());
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteAll(buyers);
        userRepository.deleteById(sellerUser.getUid());
    }

    private void pgSucceedsSlowly() {
        given(paymentGateway.approvePayment(any(), anyInt())).willAnswer(invocation -> {
            pgCalls.incrementAndGet();
            Thread.sleep(PG_LATENCY_MS);
            return 9_000_000_000_000L + pgCalls.get();
        });
    }

    private void pgFailsSlowly() {
        given(paymentGateway.approvePayment(any(), anyInt())).willAnswer(invocation -> {
            pgCalls.incrementAndGet();
            Thread.sleep(PG_LATENCY_MS);
            throw new PgServiceUnavailableException();
        });
    }

    private void setQtySold(int qtySold) {
        GroupBuying saved = groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow();
        ReflectionTestUtils.setField(saved, "qtySold", qtySold);
        groupBuyingRepository.save(saved);
    }

    private int qtySold() {
        return groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
    }

    private Order order(User buyer) {
        return orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying).deliveryAddress("서울").qty(1)
                .unitPrice(AMOUNT).totalAmount(AMOUNT).createdAt(LocalDateTime.now()).build());
    }

    private List<Order> ordersOfGroupBuying() {
        return orderRepository.findAll().stream()
                .filter(o -> o.getGroupBuying().getGid().equals(groupBuying.getGid())).toList();
    }

    private List<Payment> paymentsOf(Order order) {
        return paymentRepository.findAll().stream()
                .filter(p -> p.getOrder().getOid().equals(order.getOid())).toList();
    }

    private PaymentRequest request(Order order) {
        return PaymentRequest.builder().oid(order.getOid()).amount(AMOUNT).pgProvider(PgProvider.LOSS_PAYMENTS).build();
    }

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

    private static String attempt(Supplier<String> action) {
        try {
            return action.get();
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
    @DisplayName("P1. 같은 주문에 결제 요청 20개가 동시에 들어와도 PG는 한 번만 호출되고 성공 결제는 한 건이다 (나머지는 진행 중 409 또는 기존 결제 200)")
    void sameOrderPaidConcurrently_mustApproveOnce() throws Exception {
        pgSucceedsSlowly();
        setQtySold(1);
        User buyer = buyers.get(0);
        Order order = order(buyer);

        List<Supplier<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            tasks.add(() -> attempt(() -> paymentService.requestPayment(buyer.getUid(), request(order)).isCreated() ? "201" : "200"));
        }
        Map<String, Integer> result = runConcurrently(tasks);

        long successPayments = paymentsOf(order).stream().filter(p -> p.getStatus() == PaymentStatus.SUCCESS).count();
        long allPayments = paymentsOf(order).size();
        OrderStatus status = orderRepository.findById(order.getOid()).orElseThrow().getOrderStatus();
        String report = "[P1 같은 주문 동시 결제 20] 결과=" + result + ", PG 호출=" + pgCalls.get() + " (기대 1)"
                + ", 결제 기록=" + allPayments + ", 그중 SUCCESS=" + successPayments + " (기대 1), 주문=" + status;
        System.out.println("[동시성 관측] " + report);

        assertThat(pgCalls.get()).as("PG가 이중 승인됐다. " + report).isEqualTo(1);
        assertThat(successPayments).as("성공 결제가 한 건이 아니다. " + report).isEqualTo(1);
        // PG 호출은 트랜잭션 밖이라 앞 요청이 끝나기 전의 요청은 409(진행 중), 끝난 뒤의 요청은 200(기존 결제)이다.
        assertThat(result.keySet()).as("예상 밖 결과. " + report)
                .allMatch(k -> k.equals("201") || k.equals("200") || k.equals("PAYMENT_IN_PROGRESS"));
        assertThat(result.get("201")).as(report).isEqualTo(1);
        assertThat(status).as(report).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
    }

    @Test
    @DisplayName("P2. 서로 다른 주문 10건의 PG 실패 보상이 동시에 일어나도 재고는 모두 복구된다 (qtySold 10 → 0)")
    void concurrentPgFailureCompensations_mustRestoreAllStock() throws Exception {
        pgFailsSlowly();
        setQtySold(10);
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            orders.add(order(buyers.get(i)));
        }

        List<Supplier<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            User buyer = buyers.get(i);
            Order order = orders.get(i);
            tasks.add(() -> attempt(() -> {
                paymentService.requestPayment(buyer.getUid(), request(order));
                return "OK";
            }));
        }
        Map<String, Integer> result = runConcurrently(tasks);

        long cancelled = ordersOfGroupBuying().stream().filter(o -> o.getOrderStatus() == OrderStatus.CANCELLED).count();
        long failedPayments = orders.stream().flatMap(o -> paymentsOf(o).stream())
                .filter(p -> p.getStatus() == PaymentStatus.FAILED).count();
        int qtySold = qtySold();
        String report = "[P2 PG 실패 보상 10건 동시] 결과=" + result + ", CANCELLED=" + cancelled
                + ", FAILED 결제=" + failedPayments + ", qtySold=" + qtySold + " (기대 0)";
        System.out.println("[동시성 관측] " + report);

        assertThat(result).as(report).containsOnlyKeys("PG_SERVICE_UNAVAILABLE");
        assertThat(cancelled).as(report).isEqualTo(10);
        assertThat(failedPayments).as(report).isEqualTo(10);
        assertThat(qtySold).as("복구해야 할 재고가 일부만 반영됐다(갱신 손실). " + report).isZero();
    }

    @Test
    @DisplayName("P3. 결제와 취소가 같은 주문에 동시에 들어와도 결과는 둘 중 하나다: 결제 완료(재고 유지) 또는 취소(성공 결제 없음, 재고 복구)")
    void paymentAndCancelOnSameOrder_mustEndConsistently() throws Exception {
        pgSucceedsSlowly();
        int pairs = 20;
        setQtySold(pairs);
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            orders.add(order(buyers.get(i)));
        }

        Map<Long, String> cancelOutcome = new ConcurrentHashMap<>();   // 주문별 취소 요청의 응답 결과
        List<Supplier<String>> tasks = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            User buyer = buyers.get(i);
            Order order = orders.get(i);
            tasks.add(() -> "결제:" + attempt(() -> paymentService.requestPayment(buyer.getUid(), request(order)).isCreated() ? "OK" : "기존"));
            tasks.add(() -> {
                String outcome = attempt(() -> {
                    orderService.cancelOrder(buyer.getUid(), order.getOid());
                    return "OK";
                });
                cancelOutcome.put(order.getOid(), outcome);
                return "취소:" + outcome;
            });
        }
        Map<String, Integer> result = runConcurrently(tasks);

        int contradictions = 0;   // 모순된 주문 수
        int cancelToldOkButPaid = 0;   // 취소 성공(200)을 응답받았는데 최종 상태는 결제 완료인 주문
        int paid = 0;
        int cancelled = 0;
        for (Order order : orders) {
            Order saved = orderRepository.findById(order.getOid()).orElseThrow();
            boolean hasSuccessPayment = paymentsOf(order).stream().anyMatch(p -> p.getStatus() == PaymentStatus.SUCCESS);
            if (saved.getOrderStatus() == OrderStatus.CANCELLED) {
                cancelled++;
                if (hasSuccessPayment) {
                    contradictions++;   // 돈은 받았는데 주문은 취소됨
                }
            } else if (saved.getOrderStatus() == OrderStatus.PAYMENT_COMPLETED) {
                paid++;
                if (!hasSuccessPayment) {
                    contradictions++;
                }
                if ("OK".equals(cancelOutcome.get(order.getOid()))) {
                    cancelToldOkButPaid++;   // 사용자에게는 "취소됐다"고 알렸는데 결제가 완료됨
                    contradictions++;
                }
            } else {
                contradictions++;   // ORDER_CREATED로 남은 것도 비정상
            }
        }
        int qtySold = qtySold();
        String report = "[P3 결제 vs 취소 " + pairs + "쌍] 결과=" + result + ", 최종 결제 완료=" + paid + ", 최종 취소=" + cancelled
                + ", 취소 성공 응답인데 결제 완료=" + cancelToldOkButPaid + ", 모순된 주문=" + contradictions + " (기대 0)"
                + ", qtySold=" + qtySold + " (기대 " + paid + ")";
        System.out.println("[동시성 관측] " + report);

        assertThat(contradictions).as("결제와 취소가 모순되게 끝난 주문이 있다. " + report).isZero();
        assertThat(qtySold).as("재고 카운터가 결제 완료 주문 수와 다르다. " + report).isEqualTo(paid);
    }
}
