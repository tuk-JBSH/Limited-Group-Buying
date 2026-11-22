package com.groupbuying.domain.order;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 주문 상세(GET /api/v1/orders/{oid}): 본인만 200, 타인 403, 없는 주문 404, N+1
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OrderDetailControllerTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 8, 21, 10, 0, 0);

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

    private Product product;
    private GroupBuying groupBuying;

    @BeforeEach
    void setUp() {
        User sellerUser = saveUser("seller@abc.com");
        Seller seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        product = productRepository.save(Product.builder().name("아티스트 한정판 LP 앨범").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(1)
                .qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(BASE.minusDays(1)).endAt(BASE.plusDays(1)).build());
    }

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private Order saveOrder(User user, OrderStatus status) {
        Order order = orderRepository.save(Order.builder().user(user).groupBuying(groupBuying)
                .deliveryAddress("서울특별시 강남구 테헤란로 123 4층").qty(1).unitPrice(99000).totalAmount(99000)
                .createdAt(BASE).build());
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private ResultActions detail(String authorization, String oid) throws Exception {
        var request = get("/api/v1/orders/" + oid);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("본인 주문은 200으로 명세의 필드가 조회된다 (product 중첩, uid 없음)")
    void detail_ownOrder_returns200() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = saveOrder(buyer, OrderStatus.ORDER_CREATED);

        detail(bearer(buyer), String.valueOf(order.getOid()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.oid").value(order.getOid()))
                .andExpect(jsonPath("$.data.gid").value(groupBuying.getGid()))
                .andExpect(jsonPath("$.data.product.pid").value(product.getPid()))
                .andExpect(jsonPath("$.data.product.name").value("아티스트 한정판 LP 앨범"))
                .andExpect(jsonPath("$.data.deliveryAddress").value("서울특별시 강남구 테헤란로 123 4층"))
                .andExpect(jsonPath("$.data.qty").value(1))
                .andExpect(jsonPath("$.data.totalAmount").value(99000))
                .andExpect(jsonPath("$.data.orderStatus").value("ORDER_CREATED"))
                .andExpect(jsonPath("$.data.createdAt").isString())
                .andExpect(jsonPath("$.data.expiresAt").isString())
                .andExpect(jsonPath("$.data.uid").doesNotExist())
                .andExpect(jsonPath("$.data.productIdentifier").doesNotExist());
    }

    @Test
    @DisplayName("취소·결제 완료 주문도 본인이면 조회된다")
    void detail_anyStatus_returns200() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order cancelled = saveOrder(buyer, OrderStatus.CANCELLED);
        Order paid = saveOrder(buyer, OrderStatus.PAYMENT_COMPLETED);

        detail(bearer(buyer), String.valueOf(cancelled.getOid()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.orderStatus").value("CANCELLED"));
        detail(bearer(buyer), String.valueOf(paid.getOid()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.orderStatus").value("PAYMENT_COMPLETED"));
    }

    @Test
    @DisplayName("다른 사용자의 주문은 403 FORBIDDEN_ACCESS (내용은 노출되지 않는다)")
    void detail_otherUsersOrder_returns403() throws Exception {
        User owner = saveUser("owner@abc.com");
        User other = saveUser("other@abc.com");
        Order order = saveOrder(owner, OrderStatus.ORDER_CREATED);

        detail(bearer(other), String.valueOf(order.getOid()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("없는 oid는 404 RESOURCE_NOT_FOUND")
    void detail_unknownOid_returns404() throws Exception {
        User buyer = saveUser("buyer@abc.com");

        detail(bearer(buyer), "987654321")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.RESOURCE_NOT_FOUND.name()));
    }

    @Test
    @DisplayName("oid가 숫자가 아니면 400 INVALID_INPUT")
    void detail_nonNumericOid_returns400() throws Exception {
        detail(bearer(saveUser("buyer@abc.com")), "abc")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }

    @Test
    @DisplayName("토큰이 없으면 401 UNAUTHORIZED")
    void detail_withoutToken_returns401() throws Exception {
        detail(null, "1")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("N+1이 없다: 주문 + 공동구매 + 상품을 쿼리 한 번으로 읽고, 소유자 확인은 추가 조회가 없다")
    void detail_singleQuery() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = saveOrder(buyer, OrderStatus.ORDER_CREATED);
        String token = bearer(buyer);
        entityManager.flush();
        entityManager.clear();   // 영속성 컨텍스트를 비워서 연관 객체가 쿼리로 다시 읽히게 한다

        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        detail(token, String.valueOf(order.getOid())).andExpect(status().isOk());

        assertThat(statistics.getPrepareStatementCount())
                .as("join fetch로 groupBuying/product를 함께 읽고 user는 id만 확인해 추가 쿼리가 없어야 한다 (+1은 인증 필터의 탈퇴 여부 확인, 건수와 무관한 상수)").isEqualTo(2);
    }
}
