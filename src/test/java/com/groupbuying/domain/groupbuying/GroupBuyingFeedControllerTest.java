package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.Role;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/v1/groupbuyings/feed: 인증 → 컨트롤러 → 서비스 → MySQL 전체 흐름. 응답을 HTTP로 끝까지 따라가 offset API와 비교한다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroupBuyingFeedControllerTest {

    private static final String FEED = "/api/v1/groupbuyings/feed";
    private static final String LIST = "/api/v1/groupbuyings";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private GroupBuyingRepository groupBuyingRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private EntityManager entityManager;

    private String token;
    private int round;
    private final LocalDateTime base = LocalDateTime.now();

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder().email("fc@abc.com").password("hashed").name("피드컨트롤러").build());
        token = "Bearer " + jwtTokenProvider.createToken(user.getUid(), Role.USER);
        Seller seller = sellerRepository.save(Seller.builder().businessNum("666-66-66666").storeName("상점").user(user).build());
        Product product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        round = 0;
        LocalDateTime[] starts = {base.minusDays(5), base.minusDays(3), base.minusDays(3), base.minusDays(1), base.plusDays(1), base.plusDays(2)};
        LocalDateTime[] ends = {base.minusDays(2), base.plusDays(1), base.plusDays(3)};
        for (LocalDateTime start : starts) {
            for (LocalDateTime end : ends) {
                if (!start.isBefore(end)) continue;
                for (int qty : new int[]{0, 100}) {
                    for (int copy = 0; copy < 2; copy++) {
                        GroupBuying gb = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                                .round(++round).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                                .startAt(start).endAt(end).build());
                        ReflectionTestUtils.setField(gb, "qtySold", qty);
                    }
                }
            }
        }
        entityManager.flush();
        entityManager.clear();
    }

    private ResultActions feed(String authorization, String query) throws Exception {
        var request = get(FEED + (query == null ? "" : "?" + query));
        if (authorization != null) request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        return mockMvc.perform(request);
    }

    private JsonNode data(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("data");
    }

    private List<Long> walkFeedOverHttp(String statusParam, int size) throws Exception {
        List<Long> gids = new ArrayList<>();
        String cursor = null;
        for (int guard = 0; guard < 1000; guard++) {
            String query = "size=" + size + (statusParam == null ? "" : "&status=" + statusParam)
                    + (cursor == null ? "" : "&cursor=" + cursor);
            JsonNode data = data(feed(token, query).andExpect(status().isOk()));
            data.get("content").forEach(n -> gids.add(n.get("gid").asLong()));
            if (!data.get("hasNext").asBoolean()) {
                assertThat(data.get("nextCursor").isNull()).as("마지막 페이지의 nextCursor").isTrue();
                return gids;
            }
            cursor = data.get("nextCursor").asString();
        }
        throw new AssertionError("커서가 전진하지 않음");
    }

    private List<Long> walkOffsetOverHttp(String statusParam, int size) throws Exception {
        List<Long> gids = new ArrayList<>();
        for (int page = 0; ; page++) {
            String query = "page=" + page + "&size=" + size + (statusParam == null ? "" : "&status=" + statusParam);
            JsonNode data = objectMapper.readTree(mockMvc.perform(get(LIST + "?" + query).header(HttpHeaders.AUTHORIZATION, token))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("data");
            data.get("content").forEach(n -> gids.add(n.get("gid").asLong()));
            if (data.get("last").asBoolean()) return gids;
        }
    }

    @Test
    @DisplayName("토큰 없이 호출하면 401")
    void feed_withoutToken_returns401() throws Exception {
        feed(null, null).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("첫 페이지: 200, success, data에 content·nextCursor·hasNext, size건 이하이고 /feed가 gid로 오해되지 않는다")
    void feed_firstPage_hasExpectedShape() throws Exception {
        feed(token, "size=5")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").isArray())
                .andExpect(jsonPath("$.data.content.length()").value(5))
                .andExpect(jsonPath("$.data.nextCursor").isString())
                .andExpect(jsonPath("$.data.hasNext").value(true))
                .andExpect(jsonPath("$.data.totalElements").doesNotExist())
                .andExpect(jsonPath("$.data.pageNumber").doesNotExist());
    }

    @Test
    @DisplayName("size를 안 주면 기본 20건")
    void feed_defaultSize() throws Exception {
        feed(token, null).andExpect(status().isOk()).andExpect(jsonPath("$.data.content.length()").value(20));
    }

    @Test
    @DisplayName("nextCursor로 HTTP 요청을 이어가면 모든 상태에서 offset API와 같은 순서·같은 집합이다")
    void feed_followCursorOverHttp_equalsOffsetApi() throws Exception {
        for (String status : new String[]{null, "UPCOMING", "ONGOING", "SOLD_OUT", "ENDED"}) {
            List<Long> expected = walkOffsetOverHttp(status, 9);
            assertThat(expected).as("상태 %s 데이터", status).isNotEmpty();
            assertThat(walkFeedOverHttp(status, 4)).as("상태 %s", status)
                    .doesNotHaveDuplicates().containsExactlyElementsOf(expected);
        }
    }

    @Test
    @DisplayName("잘못된 status는 400 INVALID_INPUT (500이 아니다)")
    void feed_invalidStatus() throws Exception {
        feed(token, "status=ABC").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }

    @Test
    @DisplayName("size가 0이거나 101이면 400 INVALID_INPUT")
    void feed_invalidSize() throws Exception {
        feed(token, "size=0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        feed(token, "size=101").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("잘못된 cursor는 400 INVALID_INPUT")
    void feed_invalidCursor() throws Exception {
        feed(token, "cursor=abc").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        feed(token, "cursor=").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }
}
