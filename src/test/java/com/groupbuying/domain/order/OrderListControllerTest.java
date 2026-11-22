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

// 내 주문 목록(GET /api/v1/orders): 소유자 격리, 정렬, 페이징, 검증, N+1(쿼리 수)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OrderListControllerTest {

    private static final String URL = "/api/v1/orders";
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

    private Seller seller;
    private int round;

    @BeforeEach
    void setUp() {
        User sellerUser = saveUser("seller@abc.com");
        seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        round = 0;
    }

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    // 새 상품 + 새 공동구매를 만든다 (주문마다 서로 다른 상품이어야 N+1이 드러난다)
    private GroupBuying newGroupBuying(String productName) {
        Product product = productRepository.save(Product.builder().name(productName).category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        return groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(++round)
                .qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(BASE.minusDays(1)).endAt(BASE.plusDays(1)).build());
    }

    private Order saveOrder(User user, String productName, LocalDateTime createdAt, OrderStatus status) {
        Order order = orderRepository.save(Order.builder().user(user).groupBuying(newGroupBuying(productName))
                .deliveryAddress("서울").qty(1).unitPrice(99000).totalAmount(99000).createdAt(createdAt).build());
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private ResultActions list(String authorization, String query) throws Exception {
        var request = get(URL + (query == null ? "" : "?" + query));
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("내 주문이 명세의 필드로 조회된다 (상품명 포함, uid·배송지 없음)")
    void list_returnsOwnOrdersWithFields() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order order = saveOrder(buyer, "아티스트 한정판 LP 앨범", BASE, OrderStatus.ORDER_CREATED);

        list(bearer(buyer), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].oid").value(order.getOid()))
                .andExpect(jsonPath("$.data.content[0].gid").value(order.getGroupBuying().getGid()))
                .andExpect(jsonPath("$.data.content[0].productName").value("아티스트 한정판 LP 앨범"))
                .andExpect(jsonPath("$.data.content[0].qty").value(1))
                .andExpect(jsonPath("$.data.content[0].totalAmount").value(99000))
                .andExpect(jsonPath("$.data.content[0].orderStatus").value("ORDER_CREATED"))
                .andExpect(jsonPath("$.data.content[0].createdAt").isString())
                .andExpect(jsonPath("$.data.content[0].expiresAt").isString())
                .andExpect(jsonPath("$.data.content[0].uid").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].deliveryAddress").doesNotExist())
                .andExpect(jsonPath("$.data.pageNumber").value(0))
                .andExpect(jsonPath("$.data.pageSize").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.data.last").value(true));
    }

    @Test
    @DisplayName("다른 사용자의 주문은 보이지 않는다 (소유자 격리)")
    void list_isolatesOwners() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        User other = saveUser("other@abc.com");
        Order mine = saveOrder(buyer, "내 상품", BASE, OrderStatus.ORDER_CREATED);
        saveOrder(other, "남의 상품", BASE.plusMinutes(1), OrderStatus.ORDER_CREATED);

        list(bearer(buyer), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].oid").value(mine.getOid()))
                .andExpect(jsonPath("$.data.totalElements").value(1));
        list(bearer(other), null)
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].productName").value("남의 상품"));
    }

    @Test
    @DisplayName("최근 주문이 먼저 나온다 (createdAt 내림차순)")
    void list_sortedByCreatedAtDesc() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        Order oldest = saveOrder(buyer, "A", BASE, OrderStatus.ORDER_CREATED);
        Order newest = saveOrder(buyer, "C", BASE.plusHours(2), OrderStatus.ORDER_CREATED);
        Order middle = saveOrder(buyer, "B", BASE.plusHours(1), OrderStatus.ORDER_CREATED);

        list(bearer(buyer), null)
                .andExpect(jsonPath("$.data.content[0].oid").value(newest.getOid()))
                .andExpect(jsonPath("$.data.content[1].oid").value(middle.getOid()))
                .andExpect(jsonPath("$.data.content[2].oid").value(oldest.getOid()));
    }

    @Test
    @DisplayName("상태와 무관하게 모두 조회된다 (CANCELLED, PAYMENT_COMPLETED 포함)")
    void list_includesAllStatuses() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        saveOrder(buyer, "A", BASE, OrderStatus.CANCELLED);
        saveOrder(buyer, "B", BASE.plusMinutes(1), OrderStatus.PAYMENT_COMPLETED);
        saveOrder(buyer, "C", BASE.plusMinutes(2), OrderStatus.ORDER_CREATED);

        list(bearer(buyer), null)
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].orderStatus").value("ORDER_CREATED"))
                .andExpect(jsonPath("$.data.content[1].orderStatus").value("PAYMENT_COMPLETED"))
                .andExpect(jsonPath("$.data.content[2].orderStatus").value("CANCELLED"));
    }

    @Test
    @DisplayName("페이징: size=2면 3건이 2페이지로 나뉘고 첫 페이지는 last=false, 둘째 페이지는 last=true")
    void list_paging() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        saveOrder(buyer, "A", BASE, OrderStatus.ORDER_CREATED);
        saveOrder(buyer, "B", BASE.plusMinutes(1), OrderStatus.ORDER_CREATED);
        Order oldest = saveOrder(buyer, "C", BASE.minusMinutes(1), OrderStatus.ORDER_CREATED);
        String token = bearer(buyer);

        list(token, "page=0&size=2")
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.pageNumber").value(0))
                .andExpect(jsonPath("$.data.pageSize").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.last").value(false));
        list(token, "page=1&size=2")
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].oid").value(oldest.getOid()))
                .andExpect(jsonPath("$.data.pageNumber").value(1))
                .andExpect(jsonPath("$.data.last").value(true));
        list(token, "page=2&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(0));
    }

    @Test
    @DisplayName("주문이 없으면 빈 배열과 200")
    void list_empty() throws Exception {
        User buyer = saveUser("buyer@abc.com");

        list(bearer(buyer), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.totalPages").value(0))
                .andExpect(jsonPath("$.data.last").value(true));
    }

    @Test
    @DisplayName("size 경계: 1과 100은 허용, 0과 101은 400")
    void list_sizeBoundaries() throws Exception {
        String token = bearer(saveUser("buyer@abc.com"));

        list(token, "size=1").andExpect(status().isOk());
        list(token, "size=100").andExpect(status().isOk()).andExpect(jsonPath("$.data.pageSize").value(100));
        list(token, "size=0").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        list(token, "size=101").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }

    @Test
    @DisplayName("잘못된 page·size는 400 INVALID_INPUT (음수, 숫자 아님)")
    void list_invalidParams() throws Exception {
        String token = bearer(saveUser("buyer@abc.com"));

        list(token, "page=-1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        list(token, "page=abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        list(token, "size=abc").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("토큰이 없으면 401 UNAUTHORIZED")
    void list_withoutToken_returns401() throws Exception {
        list(null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("N+1이 없다: 서로 다른 상품 10건을 조회해도 목록 쿼리 한 번으로 상품명까지 읽는다")
    void list_noNPlusOne() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        for (int i = 0; i < 10; i++) {
            saveOrder(buyer, "상품" + i, BASE.plusMinutes(i), OrderStatus.ORDER_CREATED);
        }
        String token = bearer(buyer);
        entityManager.flush();
        entityManager.clear();   // 영속성 컨텍스트를 비워서 연관 객체가 쿼리로 다시 읽히게 한다

        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        list(token, null).andExpect(jsonPath("$.data.content.length()").value(10));

        // 결과가 size(20)보다 적은 첫 페이지는 카운트 쿼리를 생략하므로 목록 쿼리 1개만 나가야 한다.
        // (default_batch_fetch_size 때문에 지연 로딩이 건별이 아니라 배치로 나가도 쿼리 수가 늘어 잡힌다)
        assertThat(statistics.getPrepareStatementCount())
                .as("join fetch로 groupBuying/product까지 한 번에 읽어 추가 쿼리가 없어야 한다 (+1은 인증 필터의 탈퇴 여부 확인, 건수와 무관한 상수)").isEqualTo(2);
    }
}
