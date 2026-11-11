package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.exception.PgServiceUnavailableException;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.payment.gateway.PaymentGateway;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import com.groupbuying.global.security.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 결제 요청(POST /api/v1/payments/request): 상태 코드(201/200), 응답 형태, 에러 코드 매핑, 검증 실패 시 부작용 없음.
// 커밋/롤백 의미(PG 실패 보상이 실제로 커밋되는지)는 PaymentCommitSemanticsTest가 비트랜잭션으로 검증한다.
// 이 클래스는 @Transactional이라 같은 트랜잭션 안에서 상태만 확인한다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentControllerTest {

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
    @MockitoBean
    private PaymentGateway paymentGateway;

    private Seller seller;
    private Product product;
    private int round;

    @BeforeEach
    void setUp() {
        User sellerUser = saveUser("seller@abc.com");
        seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        product = productRepository.save(Product.builder().name("아티스트 한정판 LP 앨범").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        round = 0;
    }

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private GroupBuying ongoing(int qtySold) {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(++round).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(now.minusDays(1)).endAt(now.plusDays(1)).build());
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying;
    }

    private Order saveOrder(User user, GroupBuying groupBuying, OrderStatus status, LocalDateTime createdAt) {
        Order order = orderRepository.save(Order.builder().user(user).groupBuying(groupBuying)
                .deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000).createdAt(createdAt).build());
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private Order freshOrder(User user, GroupBuying groupBuying) {
        return saveOrder(user, groupBuying, OrderStatus.ORDER_CREATED, LocalDateTime.now().minusMinutes(1));
    }

    private ResultActions pay(String authorization, String body) throws Exception {
        var request = post("/api/v1/payments/request").contentType(MediaType.APPLICATION_JSON).content(body);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    private static String body(Long oid, int amount) {
        return "{\"oid\":" + oid + ",\"amount\":" + amount + ",\"pgProvider\":\"LOSS_PAYMENTS\"}";
    }

    private List<Payment> paymentsOf(Order order) {
        entityManager.flush();
        entityManager.clear();
        return paymentRepository.findAll().stream().filter(p -> p.getOrder().getOid().equals(order.getOid())).toList();
    }

    private Order reload(Order order) {
        entityManager.flush();
        entityManager.clear();
        return orderRepository.findById(order.getOid()).orElseThrow();
    }

    private int qtySoldOf(GroupBuying groupBuying) {
        entityManager.flush();
        entityManager.clear();
        return groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
    }

    // ---------- 성공 ----------

    @Test
    @DisplayName("결제 성공: 201과 응답 필드(paymentId, oid, amount, status, pgProvider, txid, requestedAt, approvedAt), 주문은 PAYMENT_COMPLETED, 재고 불변")
    void request_success_returns201() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(10);
        Order order = freshOrder(buyer, groupBuying);
        given(paymentGateway.approvePayment(any(), anyInt())).willReturn(TXID);

        pay(bearer(buyer), body(order.getOid(), 99000))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.paymentId").isNumber())
                .andExpect(jsonPath("$.data.oid").value(order.getOid()))
                .andExpect(jsonPath("$.data.amount").value(99000))
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.pgProvider").value("LOSS_PAYMENTS"))
                .andExpect(jsonPath("$.data.txid").value(TXID))
                .andExpect(jsonPath("$.data.requestedAt").isString())
                .andExpect(jsonPath("$.data.approvedAt").isString());

        assertThat(paymentsOf(order)).hasSize(1);
        assertThat(reload(order).getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(10);
    }

    @Test
    @DisplayName("이미 성공한 결제를 같은 주문으로 다시 요청하면 200과 기존 결제를 돌려주고, PG는 다시 호출하지 않으며 결제는 한 건뿐이다")
    void request_repeat_returns200WithExistingPayment() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = freshOrder(buyer, ongoing(10));
        given(paymentGateway.approvePayment(any(), anyInt())).willReturn(TXID);
        String token = bearer(buyer);

        String first = pay(token, body(order.getOid(), 99000)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        pay(token, body(order.getOid(), 99000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.txid").value(TXID));

        assertThat(first).contains("\"status\":\"SUCCESS\"");
        verify(paymentGateway, times(1)).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).hasSize(1);
    }

    // ---------- 요청 검증 ----------

    @Test
    @DisplayName("요청 본문이 잘못되면 400 INVALID_INPUT이고 PG를 호출하지 않으며 결제 기록도 없다 (oid 없음, amount 0, amount 없음, pgProvider 없음, 모르는 pgProvider, 깨진 JSON)")
    void request_invalidBody_returns400() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = freshOrder(buyer, ongoing(10));
        String token = bearer(buyer);
        Long oid = order.getOid();

        List<String> bodies = List.of(
                "{\"amount\":99000,\"pgProvider\":\"LOSS_PAYMENTS\"}",
                "{\"oid\":" + oid + ",\"amount\":0,\"pgProvider\":\"LOSS_PAYMENTS\"}",
                "{\"oid\":" + oid + ",\"pgProvider\":\"LOSS_PAYMENTS\"}",
                "{\"oid\":" + oid + ",\"amount\":99000}",
                "{\"oid\":" + oid + ",\"amount\":99000,\"pgProvider\":\"UNKNOWN_PAY\"}",
                "{\"oid\":0,\"amount\":99000,\"pgProvider\":\"LOSS_PAYMENTS\"}",
                "{not json");
        for (String invalid : bodies) {
            pay(token, invalid)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        }

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).isEmpty();
        assertThat(reload(order).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
    }

    @Test
    @DisplayName("토큰이 없으면 401 UNAUTHORIZED")
    void request_withoutToken_returns401() throws Exception {
        pay(null, body(1L, 99000))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
    }

    // ---------- 비즈니스 거절 (모두 결제 기록·상태 변화·PG 호출 없음) ----------

    @Test
    @DisplayName("없는 주문은 404 RESOURCE_NOT_FOUND")
    void request_orderNotFound_returns404() throws Exception {
        User buyer = saveUser("buyer@abc.com");

        pay(bearer(buyer), body(987654321L, 99000))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.RESOURCE_NOT_FOUND.name()));

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
    }

    @Test
    @DisplayName("다른 사용자의 주문은 403 FORBIDDEN_ACCESS, 결제 기록·주문 상태·PG 호출 없음")
    void request_otherUsersOrder_returns403() throws Exception {
        User owner = saveUser("owner@abc.com");
        User other = saveUser("other@abc.com");
        Order order = freshOrder(owner, ongoing(10));

        pay(bearer(other), body(order.getOid(), 99000))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()));

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).isEmpty();
        assertThat(reload(order).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
    }

    @Test
    @DisplayName("취소된 주문은 409 ALREADY_PROCESSED_ORDER, 결제 기록 없음")
    void request_cancelledOrder_returns409() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = saveOrder(buyer, ongoing(10), OrderStatus.CANCELLED, LocalDateTime.now().minusMinutes(1));

        pay(bearer(buyer), body(order.getOid(), 99000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ALREADY_PROCESSED_ORDER.name()));

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).isEmpty();
    }

    @Test
    @DisplayName("성공 결제 기록 없이 PAYMENT_COMPLETED인 주문은 409 ALREADY_PROCESSED_ORDER")
    void request_paymentCompletedWithoutPayment_returns409() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = saveOrder(buyer, ongoing(10), OrderStatus.PAYMENT_COMPLETED, LocalDateTime.now().minusMinutes(1));

        pay(bearer(buyer), body(order.getOid(), 99000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ALREADY_PROCESSED_ORDER.name()));

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).isEmpty();
    }

    @Test
    @DisplayName("결제 기한이 지난 주문은 400 ORDER_EXPIRED, 결제 기록·PG 호출 없음")
    void request_expiredOrder_returns400() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = saveOrder(buyer, ongoing(10), OrderStatus.ORDER_CREATED, LocalDateTime.now().minusDays(1));

        pay(bearer(buyer), body(order.getOid(), 99000))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ORDER_EXPIRED.name()));

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).isEmpty();
    }

    @Test
    @DisplayName("주문 금액과 다르면 400 PAYMENT_AMOUNT_MISMATCH, 결제 기록·PG 호출 없고 주문은 ORDER_CREATED 그대로")
    void request_amountMismatch_returns400() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = freshOrder(buyer, ongoing(10));

        pay(bearer(buyer), body(order.getOid(), 98999))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.PAYMENT_AMOUNT_MISMATCH.name()));

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).isEmpty();
        assertThat(reload(order).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
    }

    // ---------- PG 실패 ----------

    @Test
    @DisplayName("PG 실패는 502 PG_SERVICE_UNAVAILABLE, 결제는 FAILED(txid·approvedAt 없음), 주문은 CANCELLED, 재고 1 복구")
    void request_pgFailure_returns502AndCompensates() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(10);
        Order order = freshOrder(buyer, groupBuying);
        given(paymentGateway.approvePayment(any(), anyInt())).willThrow(new PgServiceUnavailableException());

        pay(bearer(buyer), body(order.getOid(), 99000))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.PG_SERVICE_UNAVAILABLE.name()));

        List<Payment> payments = paymentsOf(order);
        assertThat(payments).hasSize(1);
        assertThat(payments.get(0).getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payments.get(0).getTxid()).isNull();
        assertThat(payments.get(0).getApprovedAt()).isNull();
        Order saved = reload(order);
        assertThat(saved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(saved.getCancelledAt()).isNotNull();
        assertThat(qtySoldOf(groupBuying)).isEqualTo(9);
    }

    @Test
    @DisplayName("PG 실패로 취소된 주문을 다시 결제 요청하면 409 ALREADY_PROCESSED_ORDER, 결제 기록은 FAILED 한 건 그대로, 재고는 한 번만 복구된다")
    void request_afterPgFailure_isRejected() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(10);
        Order order = freshOrder(buyer, groupBuying);
        given(paymentGateway.approvePayment(any(), anyInt())).willThrow(new PgServiceUnavailableException());
        String token = bearer(buyer);

        pay(token, body(order.getOid(), 99000)).andExpect(status().isBadGateway());
        pay(token, body(order.getOid(), 99000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ALREADY_PROCESSED_ORDER.name()));

        verify(paymentGateway, times(1)).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).hasSize(1);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(9);
    }

    @Test
    @DisplayName("이미 결제가 진행 중(PENDING 결제 있음)이면 409 PAYMENT_IN_PROGRESS이고 PG를 호출하지 않으며 결제 기록도 늘지 않는다")
    void request_paymentInProgress_returns409() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = freshOrder(buyer, ongoing(10));
        paymentRepository.save(Payment.builder().order(order).amount(99000).requestedAt(LocalDateTime.now())
                .pgProvider(PgProvider.LOSS_PAYMENTS).build());   // 다른 요청이 PG 응답을 기다리는 중

        pay(bearer(buyer), body(order.getOid(), 99000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.PAYMENT_IN_PROGRESS.name()));

        verify(paymentGateway, never()).approvePayment(any(), anyInt());
        assertThat(paymentsOf(order)).hasSize(1);
        assertThat(reload(order).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
    }
}
