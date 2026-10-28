package com.groupbuying.domain.product;

import com.groupbuying.common.exception.ErrorCode;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 인증·권한(SELLER) → 컨트롤러 → 서비스 → H2 전체 흐름을 검증하는 통합 테스트
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProductControllerTest {

    private static final String URL = "/api/v1/products";
    private static final String VALID = """
            {"name":"아티스트 한정판 LP 앨범","category":"ALBUM","basePrice":150000,"description":"180g 블랙 비닐 한정판 LP"}""";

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
    private JwtTokenProvider jwtTokenProvider;

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    // 판매자 등록이 끝난 상태(Seller 저장 + 역할 SELLER)의 사용자
    private User saveSeller(String email, String businessNum) {
        User user = saveUser(email);
        sellerRepository.save(Seller.builder().businessNum(businessNum).storeName("상점").user(user).build());
        user.becomeSeller();
        return user;
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private ResultActions postProduct(String authorization, String json) throws Exception {
        var request = post(URL).contentType(MediaType.APPLICATION_JSON).content(json);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("판매자가 상품을 등록하면 201, 응답에 pid·name·category·basePrice·description이 담기고 취급 관계가 저장된다")
    void create_bySeller_returns201_andLinksSeller() throws Exception {
        User seller = saveSeller("a@abc.com", "123-45-67890");

        postProduct(bearer(seller), VALID)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.pid").isNumber())
                .andExpect(jsonPath("$.data.name").value("아티스트 한정판 LP 앨범"))
                .andExpect(jsonPath("$.data.category").value("ALBUM"))
                .andExpect(jsonPath("$.data.basePrice").value(150000))
                .andExpect(jsonPath("$.data.description").value("180g 블랙 비닐 한정판 LP"));

        assertThat(productRepository.count()).isEqualTo(1);
        List<ProductSeller> links = productSellerRepository.findAll();
        assertThat(links).hasSize(1);
        assertThat(links.get(0).getSeller().getBusinessNum()).isEqualTo("123-45-67890");
        assertThat(links.get(0).getProduct().getName()).isEqualTo("아티스트 한정판 LP 앨범");
    }

    @Test
    @DisplayName("같은 상품 정보를 서로 다른 판매자가 각각 등록해도 각자 취급 관계가 저장된다")
    void create_byTwoSellers_eachGetsOwnLink() throws Exception {
        User first = saveSeller("a@abc.com", "123-45-67890");
        User second = saveSeller("b@abc.com", "111-22-33333");

        postProduct(bearer(first), VALID).andExpect(status().isCreated());
        postProduct(bearer(second), VALID).andExpect(status().isCreated());

        assertThat(productSellerRepository.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("설명 없이도 등록된다 (description은 선택)")
    void create_withoutDescription_returns201() throws Exception {
        User seller = saveSeller("a@abc.com", "123-45-67890");

        postProduct(bearer(seller), """
                {"name":"굿즈","category":"GOODS","basePrice":1000}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.category").value("GOODS"))
                .andExpect(jsonPath("$.data.description").doesNotExist());
    }

    @Test
    @DisplayName("USER 역할이 호출하면 403 FORBIDDEN_ACCESS이고 아무것도 저장되지 않는다")
    void create_byUserRole_returns403() throws Exception {
        User user = saveUser("a@abc.com");

        postProduct(bearer(user), VALID)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()));

        assertThat(productRepository.count()).isZero();
    }

    @Test
    @DisplayName("토큰의 역할은 SELLER인데 판매자 정보가 없으면(데이터 불일치) 서비스가 403으로 방어한다")
    void create_sellerRoleWithoutSellerRow_returns403() throws Exception {
        User user = saveUser("a@abc.com");
        user.becomeSeller();   // Seller 행은 만들지 않음

        postProduct(bearer(user), VALID)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()));

        assertThat(productRepository.count()).isZero();
    }

    @Test
    @DisplayName("토큰 없이 호출하면 401 UNAUTHORIZED")
    void create_withoutToken_returns401() throws Exception {
        postProduct(null, VALID)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("name 누락·공백·101자, category 누락·잘못된 값, basePrice 누락·0·음수, description 1001자는 400 INVALID_INPUT")
    void create_invalidInput_returns400() throws Exception {
        String token = bearer(saveSeller("a@abc.com", "123-45-67890"));
        String longName = "가".repeat(101);
        String longDescription = "가".repeat(1001);

        String[] invalidBodies = {
                """
                {"category":"ALBUM","basePrice":1000}""",
                """
                {"name":"  ","category":"ALBUM","basePrice":1000}""",
                "{\"name\":\"" + longName + "\",\"category\":\"ALBUM\",\"basePrice\":1000}",
                """
                {"name":"상품","basePrice":1000}""",
                """
                {"name":"상품","category":"ALBM","basePrice":1000}""",
                """
                {"name":"상품","category":"ALBUM"}""",
                """
                {"name":"상품","category":"ALBUM","basePrice":0}""",
                """
                {"name":"상품","category":"ALBUM","basePrice":-5}""",
                """
                {"name":"상품","category":"ALBUM","basePrice":10000000}""",
                "{\"name\":\"상품\",\"category\":\"ALBUM\",\"basePrice\":1000,\"description\":\"" + longDescription + "\"}"
        };
        for (String body : invalidBodies) {
            postProduct(token, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        }
        assertThat(productRepository.count()).isZero();
    }

    @Test
    @DisplayName("경계값: basePrice 상한 9,999,999는 등록된다")
    void create_maxBasePrice_returns201() throws Exception {
        String token = bearer(saveSeller("a@abc.com", "123-45-67890"));

        postProduct(token, """
                {"name":"상품","category":"ALBUM","basePrice":9999999}""")
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("경계값: name 100자, description 1000자, basePrice 1은 등록된다")
    void create_boundaryValues_returns201() throws Exception {
        String token = bearer(saveSeller("a@abc.com", "123-45-67890"));

        postProduct(token, "{\"name\":\"" + "가".repeat(100) + "\",\"category\":\"ALBUM\",\"basePrice\":1,\"description\":\""
                + "가".repeat(1000) + "\"}")
                .andExpect(status().isCreated());
    }
}
