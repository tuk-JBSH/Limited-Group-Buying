package com.groupbuying.domain.user;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.domain.address.Address;
import com.groupbuying.domain.address.AddressRepository;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.order.OrderService;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.order.dto.OrderCreateRequest;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

// 탈퇴와 주문 생성이 같은 사용자에게 동시에 오는 경우.
// 불변식: "탈퇴한 사용자에게 진행 중 주문(ORDER_CREATED·PAYMENT_COMPLETED)이 남아 있으면 안 된다".
// 두 요청 모두 사용자 행을 잠가(findByUidOnPessimisticLock) 직렬화되므로, 순서는 둘 중 하나다.
//   (a) 주문 먼저 → 탈퇴가 HAS_ACTIVE_ORDER로 거절  (b) 탈퇴 먼저 → 주문 생성이 거절돼야 한다(탈퇴한 사용자는 주문할 수 없음).
// 일부러 @Transactional을 붙이지 않는다: 각 스레드가 자기 트랜잭션을 가져야 실제 경합이 생긴다.
@SpringBootTest
class UserWithdrawConcurrencyTest {

    private static final int TRIALS = 20;

    @Autowired private UserWithdrawalService userWithdrawalService;
    @Autowired private OrderService orderService;
    @Autowired private UserRepository userRepository;
    @Autowired private AddressRepository addressRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private GroupBuyingRepository groupBuyingRepository;
    @Autowired private SellerRepository sellerRepository;
    @Autowired private ProductRepository productRepository;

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
                .qtyLimited(1000).priceGroupbuying(99000).discountRate(34.0)
                .startAt(now.minusDays(1)).endAt(now.plusDays(1)).build());
        for (int i = 0; i < TRIALS; i++) {
            User buyer = userRepository.save(User.builder().email("b" + i + "-" + key + "@abc.com").password("hashed").name("구매자" + i).build());
            addressRepository.save(Address.builder().address("서울 " + i).user(buyer).build());
            buyers.add(buyer);
        }
    }

    @AfterEach
    void tearDown() {
        List<Long> buyerIds = buyers.stream().map(User::getUid).toList();
        orderRepository.deleteAll(orderRepository.findAll().stream()
                .filter(o -> o.getGroupBuying().getGid().equals(groupBuying.getGid())).toList());
        groupBuyingRepository.deleteById(groupBuying.getGid());
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        for (Long uid : buyerIds) {
            // @Modifying 쿼리는 트랜잭션이 필요해서(이 테스트는 @Transactional이 없다) 엔티티를 읽어서 지운다
            addressRepository.deleteAll(addressRepository.findAllByUserUidOrderByAddressNumAsc(uid));
        }
        userRepository.deleteAllById(buyerIds);
        userRepository.deleteById(sellerUser.getUid());
    }

    @Test
    @DisplayName("탈퇴와 주문 생성이 동시에 와도 '탈퇴한 사용자에게 진행 중 주문이 남는' 상태는 생기지 않는다")
    void withdrawAndCreateOrder_neverLeaveActiveOrderOnWithdrawnUser() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<String> violations = new ArrayList<>();
        int withdrawnFirst = 0;
        int orderFirst = 0;

        for (User buyer : buyers) {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            boolean[] withdrawOk = {false};
            boolean[] orderOk = {false};

            Future<?> w = pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    userWithdrawalService.withdraw(buyer.getUid());
                    withdrawOk[0] = true;
                } catch (BusinessException ignored) {
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            Future<?> o = pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    orderService.createOrder(buyer.getUid(), OrderCreateRequest.builder()
                            .gid(groupBuying.getGid()).qty(1).deliveryAddress("서울").build());
                    orderOk[0] = true;
                } catch (BusinessException ignored) {
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            ready.await();
            start.countDown();
            w.get(60, TimeUnit.SECONDS);
            o.get(60, TimeUnit.SECONDS);

            User reloaded = userRepository.findById(buyer.getUid()).orElseThrow();
            List<Order> activeOrders = orderRepository.findAll().stream()
                    .filter(x -> x.getUser().getUid().equals(buyer.getUid()))
                    .filter(x -> x.getOrderStatus() != OrderStatus.CANCELLED).toList();

            if (reloaded.isWithdrawn() && !activeOrders.isEmpty()) {
                violations.add("uid=" + buyer.getUid() + " 탈퇴=" + withdrawOk[0] + " 주문=" + orderOk[0]
                        + " 진행 중 주문 " + activeOrders.size() + "건");
            }
            if (withdrawOk[0]) withdrawnFirst++;
            if (orderOk[0]) orderFirst++;
        }
        pool.shutdown();

        System.out.println("[탈퇴·주문 동시성] 시도 " + TRIALS + "회, 탈퇴 성공 " + withdrawnFirst + "회, 주문 성공 " + orderFirst + "회, 위반 " + violations.size() + "회 " + violations);
        assertThat(violations).as("탈퇴한 사용자에게 진행 중 주문이 남은 경우").isEmpty();
    }
}
