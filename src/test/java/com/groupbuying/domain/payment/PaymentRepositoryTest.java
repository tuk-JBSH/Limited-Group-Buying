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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// findByOrderOidAndStatus: "이 주문에 이미 SUCCESS 결제가 있는가"를 주문·상태 조합별로 검증한다.
@SpringBootTest
@Transactional
class PaymentRepositoryTest {

    private static final LocalDateTime T = LocalDateTime.of(2026, 8, 21, 10, 6, 10);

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

    private Order order;
    private Order otherOrder;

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
        otherOrder = orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying).deliveryAddress("서울")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(T).build());
    }

    private Payment savePayment(Order target, PaymentStatus status) {
        Payment payment = Payment.builder().order(target).amount(99000).pgProvider(PgProvider.LOSS_PAYMENTS).requestedAt(T).build();
        if (status == PaymentStatus.SUCCESS) {
            payment.approve(9876543210123L, T.plusSeconds(2));
        } else if (status == PaymentStatus.FAILED) {
            payment.fail();
        }
        return paymentRepository.save(payment);
    }

    @Test
    @DisplayName("해당 주문의 SUCCESS 결제를 찾는다")
    void finds_success() {
        Payment success = savePayment(order, PaymentStatus.SUCCESS);

        assertThat(paymentRepository.findByOrderOidAndStatus(order.getOid(), PaymentStatus.SUCCESS))
                .map(Payment::getPaymentId).contains(success.getPaymentId());
    }

    @Test
    @DisplayName("PENDING·FAILED 결제만 있으면 SUCCESS 조회는 비어 있다")
    void pendingAndFailed_areNotSuccess() {
        savePayment(order, PaymentStatus.PENDING);
        savePayment(order, PaymentStatus.FAILED);

        assertThat(paymentRepository.findByOrderOidAndStatus(order.getOid(), PaymentStatus.SUCCESS)).isEmpty();
    }

    @Test
    @DisplayName("실패한 시도가 여러 건이어도 SUCCESS 한 건만 정확히 찾는다")
    void failedAttempts_doNotHideSuccess() {
        savePayment(order, PaymentStatus.FAILED);
        savePayment(order, PaymentStatus.FAILED);
        Payment success = savePayment(order, PaymentStatus.SUCCESS);

        assertThat(paymentRepository.findByOrderOidAndStatus(order.getOid(), PaymentStatus.SUCCESS))
                .map(Payment::getPaymentId).contains(success.getPaymentId());
    }

    @Test
    @DisplayName("한계: 같은 주문에 같은 상태의 결제가 2건이면 Optional 단건 조회는 예외 (SUCCESS가 한 건이라는 규칙에 의존, 동시성은 S8)")
    void duplicateSameStatus_throws() {
        savePayment(order, PaymentStatus.FAILED);
        savePayment(order, PaymentStatus.FAILED);

        assertThatThrownBy(() -> paymentRepository.findByOrderOidAndStatus(order.getOid(), PaymentStatus.FAILED))
                .isInstanceOf(IncorrectResultSizeDataAccessException.class);
    }

    @Test
    @DisplayName("다른 주문의 SUCCESS 결제는 조회되지 않는다")
    void otherOrder_isNotFound() {
        savePayment(otherOrder, PaymentStatus.SUCCESS);

        assertThat(paymentRepository.findByOrderOidAndStatus(order.getOid(), PaymentStatus.SUCCESS)).isEmpty();
    }

    @Test
    @DisplayName("결제가 없으면 빈 결과")
    void none_isEmpty() {
        assertThat(paymentRepository.findByOrderOidAndStatus(order.getOid(), PaymentStatus.SUCCESS)).isEmpty();
    }

    @Test
    @DisplayName("findAllOrderOidWithStatusInPending: PENDING 결제가 있는 주문의 oid만 중복 없이 돌려주고, SUCCESS·FAILED만 있거나 요청하지 않은 주문은 제외한다")
    void findsOnlyOrdersWithPendingPayment_distinct() {
        savePayment(order, PaymentStatus.PENDING);
        savePayment(order, PaymentStatus.PENDING);   // 같은 주문에 PENDING 2건이어도 oid는 한 번
        savePayment(otherOrder, PaymentStatus.SUCCESS);

        assertThat(paymentRepository.findAllOrderOidWithStatusInPending(List.of(order.getOid(), otherOrder.getOid())))
                .containsExactly(order.getOid());
        assertThat(paymentRepository.findAllOrderOidWithStatusInPending(List.of(otherOrder.getOid()))).isEmpty();
    }
}
