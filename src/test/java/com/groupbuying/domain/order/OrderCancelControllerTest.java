package com.groupbuying.domain.order;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.groupbuying.GroupBuyingStatus;
import com.groupbuying.domain.payment.Payment;
import com.groupbuying.domain.payment.PaymentRepository;
import com.groupbuying.domain.payment.PgProvider;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 주문 취소(POST /api/v1/orders/{oid}/cancel): 상태 전환, 재고 복구, 권한, 상태 불변성
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OrderCancelControllerTest {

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
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PaymentRepository paymentRepository;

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

    private GroupBuying ongoing(int qtyLimited, int qtySold) {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(++round).qtyLimited(qtyLimited).priceGroupbuying(99000).discountRate(34.0)
                .startAt(now.minusHours(1)).endAt(now.plusHours(1)).build());
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying;
    }

    private Order saveOrder(User user, GroupBuying groupBuying, OrderStatus status) {
        Order order = orderRepository.save(Order.builder().user(user).groupBuying(groupBuying)
                .deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now()).build());
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private ResultActions cancel(String authorization, String oid) throws Exception {
        var request = post("/api/v1/orders/" + oid + "/cancel");
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    private ResultActions order(String authorization, Long gid) throws Exception {
        return mockMvc.perform(post("/api/v1/orders").contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .content("{\"gid\":" + gid + ",\"qty\":1,\"deliveryAddress\":\"서울\"}"));
    }

    // 영속성 컨텍스트를 비우고 DB에서 다시 읽는다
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

    @Test
    @DisplayName("본인 ORDER_CREATED 주문을 취소하면 200, 상태 CANCELLED·취소 시각 저장, 재고 1 복구")
    void cancel_ownOrder_returns200AndRestoresStock() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(100, 10);
        Order order = saveOrder(buyer, groupBuying, OrderStatus.ORDER_CREATED);

        cancel(bearer(buyer), String.valueOf(order.getOid()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.oid").value(order.getOid()))
                .andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.data.cancelledAt").isString())
                .andExpect(jsonPath("$.data.cancelTedAt").doesNotExist());

        Order saved = reload(order);
        assertThat(saved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(saved.getCancelledAt()).isNotNull();
        assertThat(qtySoldOf(groupBuying)).isEqualTo(9);
    }

    @Test
    @DisplayName("품절이던 공동구매도 취소 후 재고가 복구되어 다시 ONGOING이 된다")
    void cancel_soldOut_becomesOngoingAgain() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(1, 1);
        Order order = saveOrder(buyer, groupBuying, OrderStatus.ORDER_CREATED);
        assertThat(groupBuying.checkValidGroupBuyingStatus(LocalDateTime.now())).isEqualTo(GroupBuyingStatus.SOLD_OUT);

        cancel(bearer(buyer), String.valueOf(order.getOid())).andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();
        GroupBuying reloaded = groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow();
        assertThat(reloaded.getQtySold()).isZero();
        assertThat(reloaded.checkValidGroupBuyingStatus(LocalDateTime.now())).isEqualTo(GroupBuyingStatus.ONGOING);
    }

    @Test
    @DisplayName("이미 취소한 주문을 다시 취소하면 409 ALREADY_PROCESSED_ORDER, 재고는 두 번 복구되지 않는다")
    void cancel_twice_returns409AndStockRestoredOnce() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(100, 10);
        Order order = saveOrder(buyer, groupBuying, OrderStatus.ORDER_CREATED);
        String token = bearer(buyer);

        cancel(token, String.valueOf(order.getOid())).andExpect(status().isOk());
        cancel(token, String.valueOf(order.getOid()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ALREADY_PROCESSED_ORDER.name()));

        assertThat(qtySoldOf(groupBuying)).isEqualTo(9);
    }

    @Test
    @DisplayName("PAYMENT_COMPLETED 주문은 취소할 수 없다: 409, 상태·재고 불변")
    void cancel_paymentCompleted_returns409AndUnchanged() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(100, 10);
        Order order = saveOrder(buyer, groupBuying, OrderStatus.PAYMENT_COMPLETED);

        cancel(bearer(buyer), String.valueOf(order.getOid()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ALREADY_PROCESSED_ORDER.name()));

        Order saved = reload(order);
        assertThat(saved.getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_COMPLETED);
        assertThat(saved.getCancelledAt()).isNull();
        assertThat(qtySoldOf(groupBuying)).isEqualTo(10);
    }

    @Test
    @DisplayName("다른 사용자의 주문은 403 FORBIDDEN_ACCESS, 상태·재고 불변")
    void cancel_otherUsersOrder_returns403AndUnchanged() throws Exception {
        User owner = saveUser("owner@abc.com");
        User other = saveUser("other@abc.com");
        GroupBuying groupBuying = ongoing(100, 10);
        Order order = saveOrder(owner, groupBuying, OrderStatus.ORDER_CREATED);

        cancel(bearer(other), String.valueOf(order.getOid()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()));

        assertThat(reload(order).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(10);
    }

    @Test
    @DisplayName("없는 oid는 404, 숫자가 아니면 400, 토큰이 없으면 401")
    void cancel_notFound_invalid_unauthorized() throws Exception {
        String token = bearer(saveUser("buyer@abc.com"));

        cancel(token, "987654321")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.RESOURCE_NOT_FOUND.name()));
        cancel(token, "abc")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        cancel(null, "1")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("주문 → 취소 → 재주문 흐름: 취소 후에는 새 주문이 201로 만들어지고 재고는 다시 차감된다")
    void flow_orderCancelOrderAgain() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(100, 10);
        String token = bearer(buyer);

        String created = order(token, groupBuying.getGid()).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long firstOid = Long.valueOf(created.replaceAll(".*\"oid\":(\\d+).*", "$1"));
        assertThat(qtySoldOf(groupBuying)).isEqualTo(11);

        cancel(token, String.valueOf(firstOid)).andExpect(status().isOk());
        assertThat(qtySoldOf(groupBuying)).isEqualTo(10);

        order(token, groupBuying.getGid())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.oid").value(org.hamcrest.Matchers.not(firstOid.intValue())));
        assertThat(qtySoldOf(groupBuying)).isEqualTo(11);
        assertThat(orderRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("결제가 진행 중(PENDING 결제 있음)인 주문은 취소할 수 없다: 409 PAYMENT_IN_PROGRESS, 상태·재고 불변")
    void cancel_paymentInProgress_returns409AndUnchanged() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        GroupBuying groupBuying = ongoing(100, 10);
        Order order = saveOrder(buyer, groupBuying, OrderStatus.ORDER_CREATED);
        paymentRepository.save(Payment.builder().order(order).amount(99000).requestedAt(LocalDateTime.now())
                .pgProvider(PgProvider.LOSS_PAYMENTS).build());

        cancel(bearer(buyer), String.valueOf(order.getOid()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.PAYMENT_IN_PROGRESS.name()));

        assertThat(reload(order).getOrderStatus()).isEqualTo(OrderStatus.ORDER_CREATED);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(10);
    }
}
