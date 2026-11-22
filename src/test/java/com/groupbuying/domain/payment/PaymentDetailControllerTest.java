package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.ErrorCode;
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
import com.groupbuying.global.security.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 결제 내역 상세 조회(GET /api/v1/payments/{paymentId}): 응답 필드, 본인만, 상태 무관, 쿼리 수
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentDetailControllerTest {

    private static final long TXID = 9876543210123L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private GroupBuyingRepository groupBuyingRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private EntityManager entityManager;

    private GroupBuying groupBuying;

    @BeforeEach
    void setUp() {
        User sellerUser = saveUser("seller@abc.com");
        Seller seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        Product product = productRepository.save(Product.builder().name("아티스트 한정판 LP 앨범").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        LocalDateTime now = LocalDateTime.now();
        groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(1).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(now.minusDays(1)).endAt(now.plusDays(1)).build());
        // 결제 없는 주문을 하나 더 만들어 oid와 paymentId가 같은 숫자가 되지 않게 한다.
        // (둘이 우연히 같으면 paymentId 대신 oid로 조회하는 버그를 테스트가 구분하지 못한다)
        saveOrder(saveUser("decoy@abc.com"));
    }

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private Order saveOrder(User user) {
        return orderRepository.save(Order.builder().user(user).groupBuying(groupBuying)
                .deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000)
                .createdAt(LocalDateTime.now().minusMinutes(1)).build());
    }

    private Payment savePayment(Order order, PgProvider pgProvider) {
        return paymentRepository.save(Payment.builder().order(order).amount(99000)
                .requestedAt(LocalDateTime.now().minusSeconds(30)).pgProvider(pgProvider).build());
    }

    private Payment successPayment(User user) {
        Payment payment = savePayment(saveOrder(user), PgProvider.LOSS_PAYMENTS);
        payment.approve(TXID, LocalDateTime.now().minusSeconds(28));
        return payment;
    }

    private ResultActions detail(String authorization, String paymentId) throws Exception {
        var request = get("/api/v1/payments/" + paymentId);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("본인의 SUCCESS 결제를 조회하면 200과 모든 필드(paymentId, oid, amount, pgProvider, status, txid, requestedAt, approvedAt)")
    void detail_success_returns200() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Payment payment = successPayment(buyer);

        detail(bearer(buyer), String.valueOf(payment.getPaymentId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.paymentId").value(payment.getPaymentId()))
                .andExpect(jsonPath("$.data.oid").value(payment.getOrder().getOid()))
                .andExpect(jsonPath("$.data.amount").value(99000))
                .andExpect(jsonPath("$.data.pgProvider").value("LOSS_PAYMENTS"))
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.txid").value(TXID))
                .andExpect(jsonPath("$.data.requestedAt").isString())
                .andExpect(jsonPath("$.data.approvedAt").isString())
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    @DisplayName("FAILED 결제도 조회된다: 200, status FAILED, txid와 approvedAt은 null")
    void detail_failedPayment_returns200WithNulls() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Payment payment = savePayment(saveOrder(buyer), PgProvider.CACAO_PAY);
        payment.fail();

        detail(bearer(buyer), String.valueOf(payment.getPaymentId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.pgProvider").value("CACAO_PAY"))
                .andExpect(jsonPath("$.data.txid").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.approvedAt").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    @DisplayName("PENDING 결제도 상태로 걸러지지 않고 조회된다")
    void detail_pendingPayment_returns200() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Payment payment = savePayment(saveOrder(buyer), PgProvider.LOSS_PAYMENTS);

        detail(bearer(buyer), String.valueOf(payment.getPaymentId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    @DisplayName("같은 사용자의 결제가 여러 건이어도 요청한 paymentId의 결제만 돌려준다")
    void detail_returnsRequestedPaymentOnly() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Payment first = successPayment(buyer);
        Payment second = successPayment(buyer);

        detail(bearer(buyer), String.valueOf(first.getPaymentId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentId").value(first.getPaymentId()))
                .andExpect(jsonPath("$.data.oid").value(first.getOrder().getOid()));
        detail(bearer(buyer), String.valueOf(second.getPaymentId()))
                .andExpect(jsonPath("$.data.paymentId").value(second.getPaymentId()))
                .andExpect(jsonPath("$.data.oid").value(second.getOrder().getOid()));
    }

    @Test
    @DisplayName("다른 사용자의 결제는 403 FORBIDDEN_ACCESS")
    void detail_otherUsersPayment_returns403() throws Exception {
        User owner = saveUser("owner@abc.com");
        User other = saveUser("other@abc.com");
        Payment payment = successPayment(owner);

        detail(bearer(other), String.valueOf(payment.getPaymentId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()));
    }

    @Test
    @DisplayName("없는 paymentId는 404 RESOURCE_NOT_FOUND")
    void detail_notFound_returns404() throws Exception {
        User buyer = saveUser("buyer@abc.com");

        detail(bearer(buyer), "987654321")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.RESOURCE_NOT_FOUND.name()));
    }

    @Test
    @DisplayName("paymentId가 숫자가 아니면 400 INVALID_INPUT, 토큰이 없으면 401 UNAUTHORIZED")
    void detail_invalidId_and_noToken() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Payment payment = successPayment(buyer);

        detail(bearer(buyer), "abc")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        detail(null, String.valueOf(payment.getPaymentId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("N+1이 없다: 결제 + 주문 + 사용자를 쿼리 한 번으로 읽고, 소유자 확인에 추가 조회가 없다")
    void detail_singleQuery() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Payment payment = successPayment(buyer);
        String token = bearer(buyer);
        entityManager.flush();
        entityManager.clear();   // 영속성 컨텍스트를 비워서 연관 객체가 쿼리로 다시 읽히게 한다

        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        detail(token, String.valueOf(payment.getPaymentId())).andExpect(status().isOk());

        assertThat(statistics.getPrepareStatementCount())
                .as("join fetch로 order/user를 함께 읽어 추가 쿼리가 없어야 한다 (+1은 인증 필터의 탈퇴 여부 확인, 건수와 무관한 상수)").isEqualTo(2);
    }
}
