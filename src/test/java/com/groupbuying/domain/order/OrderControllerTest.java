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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 인증 → 컨트롤러 → 서비스 → MySQL(Testcontainers) 전체 흐름을 검증하는 주문 생성 통합 테스트
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OrderControllerTest {

    private static final String URL = "/api/v1/orders";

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

    private User sellerUser;
    private Seller seller;
    private Product product;
    private int round;

    @BeforeEach
    void setUp() {
        sellerUser = saveUser("seller@abc.com");
        seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        sellerUser.becomeSeller();
        product = productRepository.save(Product.builder().name("아티스트 한정판 LP 앨범")
                .category(ProductCategory.ALBUM).basePrice(150000).description("설명").build());
        round = 0;
    }

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private GroupBuying saveGroupBuying(int qtyLimited, int qtySold, LocalDateTime startAt, LocalDateTime endAt) {
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(++round).qtyLimited(qtyLimited).priceGroupbuying(99000).discountRate(34.0)
                .startAt(startAt).endAt(endAt).build());
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying;
    }

    private GroupBuying ongoing(int qtyLimited, int qtySold) {
        LocalDateTime now = LocalDateTime.now();
        return saveGroupBuying(qtyLimited, qtySold, now.minusHours(1), now.plusHours(1));
    }

    private String body(Object gid, Object qty, String address) {
        return "{\"gid\":" + gid + ",\"qty\":" + qty + ",\"deliveryAddress\":" + (address == null ? "null" : "\"" + address + "\"") + "}";
    }

    private String validBody(Long gid) {
        return body(gid, 1, "서울특별시 강남구 테헤란로 123 4층");
    }

    private ResultActions order(String authorization, String json) throws Exception {
        var request = post(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    private int qtySoldOf(GroupBuying groupBuying) {
        entityManager.flush();
        entityManager.clear();
        return groupBuyingRepository.findById(groupBuying.getGid()).orElseThrow().getQtySold();
    }

    @Test
    @DisplayName("주문 성공: 201, 응답 필드 확인(uid 없음), 재고 1 차감, 주문 저장, 만료는 생성 + 5분")
    void createOrder_returns201() throws Exception {
        GroupBuying groupBuying = ongoing(100, 10);
        User buyer = saveUser("buyer@abc.com");

        order(bearer(buyer), validBody(groupBuying.getGid()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.oid").isNumber())
                .andExpect(jsonPath("$.data.gid").value(groupBuying.getGid()))
                .andExpect(jsonPath("$.data.uid").doesNotExist())
                .andExpect(jsonPath("$.data.deliveryAddress").value("서울특별시 강남구 테헤란로 123 4층"))
                .andExpect(jsonPath("$.data.qty").value(1))
                .andExpect(jsonPath("$.data.unitPrice").value(99000))
                .andExpect(jsonPath("$.data.totalAmount").value(99000))
                .andExpect(jsonPath("$.data.orderStatus").value("ORDER_CREATED"))
                .andExpect(jsonPath("$.data.createdAt").isString())
                .andExpect(jsonPath("$.data.expiresAt").isString());

        assertThat(orderRepository.count()).isEqualTo(1);
        Order saved = orderRepository.findAll().get(0);
        assertThat(saved.getExpiresAt()).isEqualTo(saved.getCreatedAt().plusMinutes(5));
        assertThat(qtySoldOf(groupBuying)).isEqualTo(11);
    }

    @Test
    @DisplayName("판매자 계정도 일반 사용자처럼 주문할 수 있다")
    void createOrder_bySeller_returns201() throws Exception {
        GroupBuying groupBuying = ongoing(100, 0);

        order(bearer(sellerUser), validBody(groupBuying.getGid())).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("같은 요청을 다시 보내면 200으로 같은 주문을 돌려주고, 주문과 재고는 한 번만 반영된다")
    void createOrder_repeat_returns200AndSameOrder() throws Exception {
        GroupBuying groupBuying = ongoing(100, 10);
        String token = bearer(saveUser("buyer@abc.com"));

        String first = order(token, validBody(groupBuying.getGid())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        order(token, validBody(groupBuying.getGid()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.orderStatus").value("ORDER_CREATED"));

        assertThat(first).contains("\"oid\"");
        assertThat(orderRepository.count()).isEqualTo(1);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(11);
    }

    @Test
    @DisplayName("진행 중 주문이 있으면 다른 수량·주소로 다시 보내도 새로 만들지 않고 기존 주문을 돌려준다")
    void createOrder_repeatWithDifferentBody_returnsExisting() throws Exception {
        GroupBuying groupBuying = ongoing(100, 0);
        String token = bearer(saveUser("buyer@abc.com"));
        order(token, validBody(groupBuying.getGid())).andExpect(status().isCreated());

        order(token, body(groupBuying.getGid(), 1, "부산광역시 해운대구"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deliveryAddress").value("서울특별시 강남구 테헤란로 123 4층"));
        assertThat(orderRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("PAYMENT_COMPLETED 주문이 있어도 새로 만들지 않고 200으로 기존 주문을 돌려준다")
    void createOrder_paymentCompleted_returnsExisting() throws Exception {
        GroupBuying groupBuying = ongoing(100, 1);
        User buyer = saveUser("buyer@abc.com");
        Order paid = orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying).deliveryAddress("주소")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now()).build());
        ReflectionTestUtils.setField(paid, "orderStatus", OrderStatus.PAYMENT_COMPLETED);

        order(bearer(buyer), validBody(groupBuying.getGid()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.oid").value(paid.getOid()))
                .andExpect(jsonPath("$.data.orderStatus").value("PAYMENT_COMPLETED"));
        assertThat(orderRepository.count()).isEqualTo(1);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(1);
    }

    @Test
    @DisplayName("취소된 주문만 있으면 새 주문이 만들어진다 (201)")
    void createOrder_afterCancelled_createsNew() throws Exception {
        GroupBuying groupBuying = ongoing(100, 0);
        User buyer = saveUser("buyer@abc.com");
        Order cancelled = orderRepository.save(Order.builder().user(buyer).groupBuying(groupBuying).deliveryAddress("주소")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now().minusHours(1)).build());
        ReflectionTestUtils.setField(cancelled, "orderStatus", OrderStatus.CANCELLED);

        order(bearer(buyer), validBody(groupBuying.getGid()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.oid").value(org.hamcrest.Matchers.not(cancelled.getOid().intValue())));
        assertThat(orderRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("서로 다른 사용자는 같은 공동구매에 각각 주문할 수 있고 재고는 사용자 수만큼 차감된다")
    void createOrder_differentUsers_eachCreated() throws Exception {
        GroupBuying groupBuying = ongoing(100, 0);

        order(bearer(saveUser("a@abc.com")), validBody(groupBuying.getGid())).andExpect(status().isCreated());
        order(bearer(saveUser("b@abc.com")), validBody(groupBuying.getGid())).andExpect(status().isCreated());

        assertThat(orderRepository.count()).isEqualTo(2);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(2);
    }

    @Test
    @DisplayName("마지막 1개 주문은 성공하고, 그 다음 사용자는 409 OUT_OF_STOCK")
    void createOrder_lastOneThenSoldOut() throws Exception {
        GroupBuying groupBuying = ongoing(1, 0);

        order(bearer(saveUser("a@abc.com")), validBody(groupBuying.getGid())).andExpect(status().isCreated());
        order(bearer(saveUser("b@abc.com")), validBody(groupBuying.getGid()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.OUT_OF_STOCK.name()));

        assertThat(orderRepository.count()).isEqualTo(1);
        assertThat(qtySoldOf(groupBuying)).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 품절이면 409 OUT_OF_STOCK, 재고와 주문은 변하지 않는다")
    void createOrder_soldOut_returns409() throws Exception {
        GroupBuying groupBuying = ongoing(100, 100);

        order(bearer(saveUser("a@abc.com")), validBody(groupBuying.getGid()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.OUT_OF_STOCK.name()));

        assertThat(orderRepository.count()).isZero();
        assertThat(qtySoldOf(groupBuying)).isEqualTo(100);
    }

    @Test
    @DisplayName("오픈 전이면 400 INVALID_PERIOD")
    void createOrder_upcoming_returns400() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying groupBuying = saveGroupBuying(100, 0, now.plusHours(1), now.plusHours(2));

        order(bearer(saveUser("a@abc.com")), validBody(groupBuying.getGid()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_PERIOD.name()));
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @DisplayName("마감 후이면 400 INVALID_PERIOD (재고가 남아 있어도)")
    void createOrder_ended_returns400() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        GroupBuying groupBuying = saveGroupBuying(100, 0, now.minusHours(2), now.minusMinutes(1));

        order(bearer(saveUser("a@abc.com")), validBody(groupBuying.getGid()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_PERIOD.name()));
        assertThat(qtySoldOf(groupBuying)).isZero();
    }

    @Test
    @DisplayName("수량이 2 이상이면 400 EXCEEDED_MAX_QUANTITY, 재고·주문 변화 없음")
    void createOrder_overMaxQuantity_returns400() throws Exception {
        GroupBuying groupBuying = ongoing(100, 10);

        order(bearer(saveUser("a@abc.com")), body(groupBuying.getGid(), 2, "서울"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.EXCEEDED_MAX_QUANTITY.name()));

        assertThat(orderRepository.count()).isZero();
        assertThat(qtySoldOf(groupBuying)).isEqualTo(10);
    }

    @Test
    @DisplayName("없는 gid는 404 RESOURCE_NOT_FOUND")
    void createOrder_unknownGid_returns404() throws Exception {
        order(bearer(saveUser("a@abc.com")), validBody(987654321L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.RESOURCE_NOT_FOUND.name()));
    }

    @Test
    @DisplayName("토큰이 없으면 401 UNAUTHORIZED")
    void createOrder_withoutToken_returns401() throws Exception {
        order(null, validBody(1L))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("토큰은 유효하지만 사용자가 없으면 401 UNAUTHORIZED")
    void createOrder_tokenOfDeletedUser_returns401() throws Exception {
        GroupBuying groupBuying = ongoing(100, 0);
        String token = "Bearer " + jwtTokenProvider.createToken(987654321L, com.groupbuying.domain.user.Role.USER);

        order(token, validBody(groupBuying.getGid()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("입력 검증 실패는 400 INVALID_INPUT: gid·qty·주소 누락/범위 오류, 주소 256자, 깨진 JSON")
    void createOrder_invalidInput_returns400() throws Exception {
        GroupBuying groupBuying = ongoing(100, 0);
        String token = bearer(saveUser("a@abc.com"));
        Long gid = groupBuying.getGid();

        List<String> invalidBodies = List.of(
                body("null", 1, "서울"),                       // gid 누락
                body(0, 1, "서울"),                            // gid 1 미만
                body(gid, "null", "서울"),                     // qty 누락
                body(gid, 0, "서울"),                          // qty 1 미만
                body(gid, -1, "서울"),                         // qty 음수
                body(gid, 1, null),                            // 주소 누락
                body(gid, 1, "   "),                           // 주소 공백
                body(gid, 1, "가".repeat(256)),                // 주소 256자
                "{\"gid\":",                                   // 깨진 JSON
                ""                                             // 본문 없음
        );
        for (String json : invalidBodies) {
            order(token, json)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        }
        assertThat(orderRepository.count()).isZero();
        assertThat(qtySoldOf(groupBuying)).isZero();
    }

    @Test
    @DisplayName("주소 255자는 허용된다 (경계)")
    void createOrder_address255_isAllowed() throws Exception {
        GroupBuying groupBuying = ongoing(100, 0);

        order(bearer(saveUser("a@abc.com")), body(groupBuying.getGid(), 1, "가".repeat(255)))
                .andExpect(status().isCreated());
    }
}
