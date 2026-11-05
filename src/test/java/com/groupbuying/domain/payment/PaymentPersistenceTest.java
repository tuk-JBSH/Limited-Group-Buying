package com.groupbuying.domain.payment;

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

// V3 마이그레이션과 Payment 매핑이 실제 MySQL에서 맞는지(컬럼 이름, ENUM 값, NULL 허용, FK) 저장·재조회로 확인한다.
// ddl-auto: validate 는 ENUM 값 목록 불일치를 잡지 못하므로, 모든 열거 값을 실제로 저장해 본다.
@SpringBootTest
@Transactional
class PaymentPersistenceTest {

    private static final LocalDateTime T = LocalDateTime.of(2026, 8, 21, 10, 6, 10);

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

    private Order order;

    @BeforeEach
    void setUp() {
        User sellerUser = userRepository.save(User.builder().email("s@abc.com").password("hashed").name("판매자").build());
        User buyer = userRepository.save(User.builder().email("b@abc.com").password("hashed").name("구매자").build());
        Seller seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        Product product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(1)
                .qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(T.minusDays(1)).endAt(T.plusDays(1)).build());
        order = orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying).deliveryAddress("서울")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(T).build());
    }

    private Payment saveAndReload(Payment payment) {
        entityManager.persist(payment);
        entityManager.flush();
        entityManager.clear();
        return entityManager.find(Payment.class, payment.getPaymentId());
    }

    @Test
    @DisplayName("PENDING 결제는 txid·승인 시각이 NULL로 저장되고 FK로 주문과 연결된다")
    void pending_roundTrip() {
        Payment saved = saveAndReload(Payment.builder().order(order).amount(99000)
                .pgProvider(PgProvider.LOSS_PAYMENTS).requestedAt(T).build());

        assertThat(saved.getPaymentId()).isNotNull();
        assertThat(saved.getOrder().getOid()).isEqualTo(order.getOid());
        assertThat(saved.getAmount()).isEqualTo(99000);
        assertThat(saved.getPgProvider()).isEqualTo(PgProvider.LOSS_PAYMENTS);
        assertThat(saved.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(saved.getTxid()).isNull();
        assertThat(saved.getApprovedAt()).isNull();
        assertThat(saved.getRequestedAt()).isEqualTo(T);
    }

    @Test
    @DisplayName("SUCCESS 결제는 txid(큰 값)와 승인 시각이 그대로 저장되고, 두 PG 값 모두 ENUM에 저장된다")
    void success_roundTrip_bothProviders() {
        for (PgProvider provider : PgProvider.values()) {
            Payment payment = Payment.builder().order(order).amount(99000).pgProvider(provider).requestedAt(T).build();
            payment.approve(9876543210123L, T.plusSeconds(2));

            Payment saved = saveAndReload(payment);

            assertThat(saved.getPgProvider()).isEqualTo(provider);
            assertThat(saved.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
            assertThat(saved.getTxid()).isEqualTo(9876543210123L);
            assertThat(saved.getApprovedAt()).isEqualTo(T.plusSeconds(2));
        }
    }

    @Test
    @DisplayName("FAILED 결제가 저장되고, 같은 주문에 결제 시도가 여러 건 있을 수 있다 (유니크 없음)")
    void failed_roundTrip_multiplePerOrder() {
        Payment failed = Payment.builder().order(order).amount(99000).pgProvider(PgProvider.CACAO_PAY).requestedAt(T).build();
        failed.fail();
        Payment retry = Payment.builder().order(order).amount(99000).pgProvider(PgProvider.CACAO_PAY).requestedAt(T.plusSeconds(30)).build();

        Payment savedFailed = saveAndReload(failed);
        Payment savedRetry = saveAndReload(retry);

        assertThat(savedFailed.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(savedRetry.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(savedRetry.getPaymentId()).isNotEqualTo(savedFailed.getPaymentId());
    }
}
