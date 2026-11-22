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

import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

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
    @Autowired
    private EntityManager entityManager;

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

    // ---------- 목록 조회 (GET /api/v1/groupbuyings) ----------

    private ResultActions list(String authorization, String query) throws Exception {
        var request = get(URL + (query == null ? "" : "?" + query));
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    // 상태가 서로 다른 공동구매 5건: UPCOMING, ONGOING, SOLD_OUT(진행 중 품절), ENDED, ENDED(품절+마감)
    private void saveFiveStates(Seller seller, Product product) {
        LocalDateTime now = LocalDateTime.now();
        // startAt이 서로 다르도록 해서 정렬(startAt 내림차순) 순서가 round 1,2,3,4,5가 된다
        saveGroupBuying(seller, product, 1, 0, now.plusDays(1), now.plusDays(2));        // UPCOMING
        saveGroupBuying(seller, product, 2, 10, now.minusHours(1), now.plusHours(1));    // ONGOING
        saveGroupBuying(seller, product, 3, 100, now.minusHours(2), now.plusHours(1));   // SOLD_OUT
        saveGroupBuying(seller, product, 4, 10, now.minusDays(2), now.minusDays(1));     // ENDED
        saveGroupBuying(seller, product, 5, 100, now.minusDays(3), now.minusDays(1));    // ENDED(품절+마감)
    }

    @Test
    @DisplayName("목록: 상태 필터 없이 조회하면 전체가 startAt 내림차순으로, 페이지 정보와 함께 나온다")
    void list_all_sortedByStartAtDesc_withPageInfo() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        saveFiveStates(seller.seller(), product);

        list(bearer(saveUser("buyer@abc.com")), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content.length()").value(5))
                .andExpect(jsonPath("$.data.content[0].round").value(1))   // startAt이 가장 늦은 것부터
                .andExpect(jsonPath("$.data.content[1].round").value(2))
                .andExpect(jsonPath("$.data.content[2].round").value(3))
                .andExpect(jsonPath("$.data.content[3].round").value(4))
                .andExpect(jsonPath("$.data.content[4].round").value(5))
                .andExpect(jsonPath("$.data.pageNumber").value(0))
                .andExpect(jsonPath("$.data.pageSize").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(5))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.data.last").value(true));
    }

    @Test
    @DisplayName("목록: 상태별 필터는 서로 겹치지 않고, 합치면 전체와 같다 (품절+마감은 ENDED)")
    void list_statusFilters_arePartitionOfAll() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        saveFiveStates(seller.seller(), product);
        String token = bearer(saveUser("buyer@abc.com"));

        list(token, "status=UPCOMING").andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].status").value("UPCOMING"));
        list(token, "status=ONGOING").andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].status").value("ONGOING"));
        list(token, "status=SOLD_OUT").andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].status").value("SOLD_OUT"));
        list(token, "status=ENDED").andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].status").value("ENDED"))
                .andExpect(jsonPath("$.data.content[1].status").value("ENDED"));
    }

    @Test
    @DisplayName("목록: 페이징 — size 2로 나누면 3페이지, 마지막 페이지만 last=true")
    void list_paging() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        saveFiveStates(seller.seller(), product);
        String token = bearer(saveUser("buyer@abc.com"));

        list(token, "page=0&size=2").andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(5)).andExpect(jsonPath("$.data.totalPages").value(3))
                .andExpect(jsonPath("$.data.last").value(false));
        list(token, "page=2&size=2").andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.pageNumber").value(2)).andExpect(jsonPath("$.data.last").value(true));
        list(token, "page=9&size=2").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(0));
    }

    @Test
    @DisplayName("목록: 빈 결과는 200과 빈 배열")
    void list_empty() throws Exception {
        list(bearer(saveUser("buyer@abc.com")), "status=ONGOING")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("목록: 항목은 명세의 필드(storeName은 평평하게, product는 pid·name·basePrice만)를 담는다")
    void list_itemShape() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        LocalDateTime now = LocalDateTime.now();
        saveGroupBuying(seller.seller(), product, 1, 45, now.minusHours(1), now.plusHours(1));

        list(bearer(saveUser("buyer@abc.com")), null)
                .andExpect(jsonPath("$.data.content[0].storeName").value("상점"))
                .andExpect(jsonPath("$.data.content[0].product.pid").value(product.getPid()))
                .andExpect(jsonPath("$.data.content[0].product.name").value("아티스트 한정판 LP 앨범"))
                .andExpect(jsonPath("$.data.content[0].product.basePrice").value(150000))
                .andExpect(jsonPath("$.data.content[0].product.description").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].seller").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].remainingQty").value(55))
                .andExpect(jsonPath("$.data.content[0].status").value("ONGOING"));
    }

    @Test
    @DisplayName("목록: 범위를 벗어난 page/size는 400 INVALID_INPUT, 토큰이 없으면 401")
    void list_invalidParams_andAnonymous() throws Exception {
        String token = bearer(saveUser("buyer@abc.com"));

        list(token, "page=-1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        list(token, "size=0").andExpect(status().isBadRequest());
        list(token, "size=101").andExpect(status().isBadRequest());
        list(token, "size=100").andExpect(status().isOk());
        list(null, null).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("목록: 잘못된 status 값(ABC)은 500이 아니라 400 INVALID_INPUT")
    void list_invalidStatus_returns400() throws Exception {
        list(bearer(saveUser("buyer@abc.com")), "status=ABC")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }

    @Test
    @DisplayName("목록: 조회 쿼리 수는 건수와 무관하다 — 20건이어도 SELECT는 정확히 세 번(id 목록 + 건수 + id로 엔티티·상품·판매자 한 번에)")
    void list_queryCountIsConstant() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        LocalDateTime now = LocalDateTime.now();
        for (int round = 1; round <= 20; round++) {
            saveGroupBuying(seller.seller(), product, round, 0, now.minusHours(1), now.plusHours(1));
        }
        String token = bearer(saveUser("buyer@abc.com"));
        entityManager.flush();
        entityManager.clear();   // 영속성 컨텍스트를 비워서 연관 객체가 쿼리로 다시 읽히게 한다

        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        list(token, "status=ONGOING").andExpect(jsonPath("$.data.content.length()").value(20));

        assertThat(statistics.getPrepareStatementCount())
                .as("id 목록 + 건수 + 엔티티(join fetch) 외에 건별 조회나 지연 로딩 쿼리가 없어야 한다 (+1은 인증 필터의 탈퇴 여부 확인, 건수와 무관한 상수)").isEqualTo(4);
    }

    @Test
    @DisplayName("목록: gid 오름차순과 startAt 내림차순이 정반대여도 응답은 startAt 내림차순이다 (id로 다시 읽은 엔티티의 순서를 1단계 순서로 복원)")
    void list_orderFollowsStartAtDesc_evenWhenGidOrderIsOpposite() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        LocalDateTime now = LocalDateTime.now();
        // round 1이 가장 먼저 저장(gid가 가장 작음)되지만 startAt은 가장 이르다 → 정렬 결과는 round 5, 4, 3, 2, 1
        for (int round = 1; round <= 5; round++) {
            saveGroupBuying(seller.seller(), product, round, 0, now.minusDays(6 - round), now.plusDays(10));
        }
        String token = bearer(saveUser("buyer@abc.com"));

        list(token, null)
                .andExpect(jsonPath("$.data.content.length()").value(5))
                .andExpect(jsonPath("$.data.content[0].round").value(5))
                .andExpect(jsonPath("$.data.content[1].round").value(4))
                .andExpect(jsonPath("$.data.content[2].round").value(3))
                .andExpect(jsonPath("$.data.content[3].round").value(2))
                .andExpect(jsonPath("$.data.content[4].round").value(1));
    }

    @Test
    @DisplayName("목록: 페이지를 나눠 읽어도 정렬이 이어지고 각 페이지의 내용·건수가 맞다 (size 2)")
    void list_paging_slicesInStartAtDescOrder() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        LocalDateTime now = LocalDateTime.now();
        for (int round = 1; round <= 5; round++) {
            saveGroupBuying(seller.seller(), product, round, 0, now.minusDays(6 - round), now.plusDays(10));
        }
        String token = bearer(saveUser("buyer@abc.com"));

        list(token, "page=0&size=2")
                .andExpect(jsonPath("$.data.content[0].round").value(5))
                .andExpect(jsonPath("$.data.content[1].round").value(4))
                .andExpect(jsonPath("$.data.totalElements").value(5))
                .andExpect(jsonPath("$.data.totalPages").value(3))
                .andExpect(jsonPath("$.data.last").value(false));
        list(token, "page=2&size=2")
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].round").value(1))
                .andExpect(jsonPath("$.data.last").value(true));
    }

    @Test
    @DisplayName("목록: 범위를 넘은 페이지는 200이고 빈 목록, 건수는 그대로다 (빈 id 목록으로 엔티티를 읽지 않아도 오류 없음)")
    void list_pageBeyondLast_returnsEmptyContent() throws Exception {
        SellerContext seller = saveSeller("a@abc.com", "123-45-67890");
        Product product = saveProductHandledBy(seller.seller(), 150000);
        saveFiveStates(seller.seller(), product);

        list(bearer(saveUser("buyer@abc.com")), "page=9&size=20")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(5))
                .andExpect(jsonPath("$.data.last").value(true));
    }
}
