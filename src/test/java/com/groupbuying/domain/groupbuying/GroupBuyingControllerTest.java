package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.product.ProductSeller;
import com.groupbuying.domain.product.ProductSellerRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import com.groupbuying.global.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 인증·권한(SELLER) → 컨트롤러 → 서비스 → H2 전체 흐름을 검증하는 통합 테스트
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroupBuyingControllerTest {

    private static final String URL = "/api/v1/groupbuyings";
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private ProductSellerRepository productSellerRepository;
    @Autowired
    private GroupBuyingRepository groupBuyingRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    private record SellerContext(User user, Seller seller) { }

    private SellerContext saveSeller(String email, String businessNum) {
        User user = saveUser(email);
        Seller seller = sellerRepository.save(Seller.builder().businessNum(businessNum).storeName("상점").user(user).build());
        user.becomeSeller();
        return new SellerContext(user, seller);
    }

    // 상품을 저장하고 주어진 판매자와 취급 관계를 맺는다
    private Product saveProductHandledBy(Seller seller, int basePrice) {
        Product product = productRepository.save(Product.builder().name("아티스트 한정판 LP 앨범")
                .category(ProductCategory.ALBUM).basePrice(basePrice).description("설명").build());
        productSellerRepository.save(ProductSeller.builder().seller(seller).product(product).build());
        return product;
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private String body(Long pid, int round, int qty, int price, LocalDateTime startAt, LocalDateTime endAt) {
        return "{\"pid\":" + pid + ",\"round\":" + round + ",\"qtyLimited\":" + qty + ",\"priceGroupbuying\":" + price
                + ",\"startAt\":\"" + startAt.format(ISO) + "\",\"endAt\":\"" + endAt.format(ISO) + "\"}";
    }

    private String validBody(Long pid) {
        LocalDateTime now = LocalDateTime.now();
        return body(pid, 1, 100, 99000, now.plusDays(1), now.plusDays(2));
    }

    private ResultActions create(String authorization, String json) throws Exception {
        var request = post(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("판매자가 자기 상품으로 개설하면 201, 서버가 계산한 할인율·qtySold 0·UPCOMING이 응답되고 저장된다")
    void create_bySeller_returns201() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);

        create(bearer(seller.user()), validBody(product.getPid()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.gid").isNumber())
                .andExpect(jsonPath("$.data.sid").value(seller.seller().getSid()))
                .andExpect(jsonPath("$.data.pid").value(product.getPid()))
                .andExpect(jsonPath("$.data.round").value(1))
                .andExpect(jsonPath("$.data.qtyLimited").value(100))
                .andExpect(jsonPath("$.data.qtySold").value(0))
                .andExpect(jsonPath("$.data.priceGroupbuying").value(99000))
                .andExpect(jsonPath("$.data.discountRate").value(34.0))
                .andExpect(jsonPath("$.data.status").value("UPCOMING"));

        assertThat(groupBuyingRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 시작한 시각으로 개설하면 응답 상태가 ONGOING")
    void create_startInPast_returnsOngoing() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        LocalDateTime now = LocalDateTime.now();

        create(bearer(seller.user()), body(product.getPid(), 1, 100, 99000, now.minusHours(1), now.plusHours(1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("ONGOING"));
    }

    @Test
    @DisplayName("같은 상품의 다른 회차는 개설되고, 같은 회차는 409 DUPLICATE_ROUND")
    void create_sameRound_returns409_otherRoundOk() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        String token = bearer(seller.user());
        LocalDateTime now = LocalDateTime.now();

        create(token, body(product.getPid(), 1, 100, 99000, now.plusDays(1), now.plusDays(2))).andExpect(status().isCreated());
        create(token, body(product.getPid(), 2, 100, 99000, now.plusDays(1), now.plusDays(2))).andExpect(status().isCreated());
        create(token, body(product.getPid(), 1, 50, 90000, now.plusDays(3), now.plusDays(4)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.DUPLICATE_ROUND.name()));

        assertThat(groupBuyingRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("USER 역할은 403 FORBIDDEN_ACCESS, 토큰이 없으면 401 UNAUTHORIZED")
    void create_byUserOrAnonymous_isRejected() throws Exception {
        User user = saveUser("a@abc.com");

        create(bearer(user), validBody(1L))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()));
        create(null, validBody(1L))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("다른 판매자의 상품(취급하지 않는 상품)으로 개설하면 403")
    void create_productOfOtherSeller_returns403() throws Exception {
        SellerContext me = saveSeller("a@abc.com", "123-45-67890");
        SellerContext other = saveSeller("b@abc.com", "111-22-33333");
        Product othersProduct = saveProductHandledBy(other.seller(), 150000);

        create(bearer(me.user()), validBody(othersProduct.getPid()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()));
        assertThat(groupBuyingRepository.count()).isZero();
    }

    @Test
    @DisplayName("존재하지 않는 상품(pid)이면 404 RESOURCE_NOT_FOUND")
    void create_unknownProduct_returns404() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");

        create(bearer(seller.user()), validBody(987654321L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.RESOURCE_NOT_FOUND.name()));
    }

    @Test
    @DisplayName("서비스 검증: 시작 ≥ 종료, 할인가 > 기본가는 400 INVALID_INPUT, 할인가 = 기본가는 허용")
    void create_serviceValidation() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        String token = bearer(seller.user());
        LocalDateTime start = LocalDateTime.now().plusDays(1);

        create(token, body(product.getPid(), 1, 100, 99000, start, start))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        create(token, body(product.getPid(), 1, 100, 150001, start, start.plusDays(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        create(token, body(product.getPid(), 1, 100, 150000, start, start.plusDays(1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.discountRate").value(0.0));
    }

    @Test
    @DisplayName("요청 검증: pid·필드 누락, 범위 밖(round·수량·가격), 이미 지난 종료 일시는 400 INVALID_INPUT")
    void create_requestValidation_returns400() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 9_999_999);
        String token = bearer(seller.user());
        Long pid = product.getPid();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime start = now.plusDays(1);
        LocalDateTime end = now.plusDays(2);

        String[] invalid = {
                "{}",
                body(0L, 1, 100, 99000, start, end),
                body(pid, 0, 100, 99000, start, end),
                body(pid, 100, 100, 99000, start, end),
                body(pid, 1, 0, 99000, start, end),
                body(pid, 1, 100_000, 99000, start, end),
                body(pid, 1, 100, 0, start, end),
                body(pid, 1, 100, 10_000_000, start, end),
                body(pid, 1, 100, 99000, now.minusDays(2), now.minusDays(1))
        };
        for (String json : invalid) {
            create(token, json)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        }
        assertThat(groupBuyingRepository.count()).isZero();
    }

    @Test
    @DisplayName("경계값: round 99, 수량 99,999, 가격 9,999,999는 개설된다")
    void create_boundaryValues_returns201() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 9_999_999);
        LocalDateTime now = LocalDateTime.now();

        create(bearer(seller.user()), body(product.getPid(), 99, 99_999, 9_999_999, now.plusDays(1), now.plusDays(2)))
                .andExpect(status().isCreated());
    }

    // ---------- 상세 조회 (GET /api/v1/groupbuyings/{gid}) ----------

    private GroupBuying saveGroupBuying(Seller seller, Product product, int round, int qtySold, LocalDateTime startAt, LocalDateTime endAt) {
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(round).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(startAt).endAt(endAt).build());
        org.springframework.test.util.ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying;
    }

    private ResultActions detail(String authorization, Long gid) throws Exception {
        var request = get(URL + "/" + gid);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("상세 조회: 로그인한 일반 사용자도 200으로 조회하고, 명세의 필드와 계산된 값(잔여 수량·유효 상태)을 받는다")
    void detail_byUser_returns200WithSpecFields() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        LocalDateTime now = LocalDateTime.now();
        GroupBuying groupBuying = saveGroupBuying(seller.seller(), product, 1, 45, now.minusHours(1), now.plusHours(1));
        User buyer = saveUser("buyer@abc.com");

        detail(bearer(buyer), groupBuying.getGid())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.gid").value(groupBuying.getGid()))
                .andExpect(jsonPath("$.data.round").value(1))
                .andExpect(jsonPath("$.data.product.pid").value(product.getPid()))
                .andExpect(jsonPath("$.data.product.name").value("아티스트 한정판 LP 앨범"))
                .andExpect(jsonPath("$.data.product.basePrice").value(150000))
                .andExpect(jsonPath("$.data.product.description").value("설명"))
                .andExpect(jsonPath("$.data.seller.sid").value(seller.seller().getSid()))
                .andExpect(jsonPath("$.data.seller.storeName").value("상점"))
                .andExpect(jsonPath("$.data.qtyLimited").value(100))
                .andExpect(jsonPath("$.data.qtySold").value(45))
                .andExpect(jsonPath("$.data.remainingQty").value(55))
                .andExpect(jsonPath("$.data.priceGroupbuying").value(99000))
                .andExpect(jsonPath("$.data.discountRate").value(34.0))
                .andExpect(jsonPath("$.data.status").value("ONGOING"));
    }

    @Test
    @DisplayName("상세 조회: 사업자등록번호(businessNum) 같은 비공개 값은 응답에 없다")
    void detail_doesNotExposePrivateFields() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        LocalDateTime now = LocalDateTime.now();
        GroupBuying groupBuying = saveGroupBuying(seller.seller(), product, 1, 0, now.plusDays(1), now.plusDays(2));

        detail(bearer(saveUser("buyer@abc.com")), groupBuying.getGid())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.seller.businessNum").doesNotExist())
                .andExpect(jsonPath("$.data.product.category").doesNotExist())
                .andExpect(jsonPath("$.data.status").value("UPCOMING"));
    }

    @Test
    @DisplayName("상세 조회: 시간·재고에 따라 SOLD_OUT / ENDED로 계산된다 (품절+마감은 ENDED)")
    void detail_statusIsComputedFromTimeAndStock() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        LocalDateTime now = LocalDateTime.now();
        String token = bearer(saveUser("buyer@abc.com"));
        GroupBuying soldOut = saveGroupBuying(seller.seller(), product, 1, 100, now.minusHours(1), now.plusHours(1));
        GroupBuying ended = saveGroupBuying(seller.seller(), product, 2, 10, now.minusDays(2), now.minusDays(1));
        GroupBuying soldOutAndEnded = saveGroupBuying(seller.seller(), product, 3, 100, now.minusDays(2), now.minusDays(1));

        detail(token, soldOut.getGid()).andExpect(jsonPath("$.data.status").value("SOLD_OUT"));
        detail(token, ended.getGid()).andExpect(jsonPath("$.data.status").value("ENDED"));
        detail(token, soldOutAndEnded.getGid()).andExpect(jsonPath("$.data.status").value("ENDED"));
    }

    @Test
    @DisplayName("상세 조회: 없는 gid는 404, 토큰이 없으면 401")
    void detail_unknownGidOrAnonymous() throws Exception {
        String token = bearer(saveUser("buyer@abc.com"));

        detail(token, 987654321L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.RESOURCE_NOT_FOUND.name()));
        detail(null, 1L)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }
}
