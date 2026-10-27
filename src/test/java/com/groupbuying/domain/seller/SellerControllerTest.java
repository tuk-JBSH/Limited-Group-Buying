package com.groupbuying.domain.seller;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.seller.dto.SellerRegisterRequest;
import com.groupbuying.domain.user.Role;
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
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 판매자 등록 → 역할 변경 → (재로그인 전/후) 권한까지 확인하는 통합 테스트
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SellerControllerTest {

    private static final String SELLERS = "/api/v1/users/sellers";
    private static final String PRODUCTS = "/api/v1/products";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    private String tokenOf(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private ResultActions register(String authorization, String businessNum, String storeName) throws Exception {
        String body = objectMapper.writeValueAsString(
                SellerRegisterRequest.builder().businessNum(businessNum).storeName(storeName).build());
        var request = post(SELLERS).contentType(MediaType.APPLICATION_JSON).content(body);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    private int productsStatus(String authorization) throws Exception {
        return mockMvc.perform(post(PRODUCTS).header(HttpHeaders.AUTHORIZATION, authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("판매자 등록 -> 201, sid·사업자번호·상호명 응답(uid 비노출), 역할이 SELLER로 변경되고 판매자가 저장된다")
    void register_success_returns201_andChangesRole() throws Exception {
        User user = saveUser("a@abc.com");

        register(tokenOf(user), "123-45-67890", "테크스토어")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.sid").isNumber())
                .andExpect(jsonPath("$.data.businessNum").value("123-45-67890"))
                .andExpect(jsonPath("$.data.storeName").value("테크스토어"))
                .andExpect(jsonPath("$.data.uid").doesNotExist());

        assertThat(userRepository.findById(user.getUid()).orElseThrow().getRole()).isEqualTo(Role.SELLER);
        assertThat(sellerRepository.existsByUserUid(user.getUid())).isTrue();
    }

    @Test
    @DisplayName("재로그인 전의 기존 토큰은 여전히 USER라 상품 등록이 403, 새 토큰(SELLER)은 통과한다")
    void afterRegister_oldTokenStillUser_newTokenIsSeller() throws Exception {
        User user = saveUser("a@abc.com");
        String oldToken = tokenOf(user);

        register(oldToken, "123-45-67890", "테크스토어").andExpect(status().isCreated());

        assertThat(productsStatus(oldToken)).isEqualTo(403);
        String newToken = tokenOf(userRepository.findById(user.getUid()).orElseThrow());
        assertThat(productsStatus(newToken)).isNotIn(401, 403);
    }

    @Test
    @DisplayName("이미 판매자인 사용자가 다시 등록하면 409 ALREADY_SELLER")
    void register_alreadySeller_returns409() throws Exception {
        User user = saveUser("a@abc.com");
        register(tokenOf(user), "123-45-67890", "테크스토어").andExpect(status().isCreated());

        register(tokenOf(user), "111-22-33333", "다른 상점")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ALREADY_SELLER.name()));
    }

    @Test
    @DisplayName("다른 판매자가 쓰는 사업자번호면 409 DUPLICATE_BUSINESS_NUM, 역할은 바뀌지 않는다")
    void register_duplicateBusinessNum_returns409() throws Exception {
        User first = saveUser("a@abc.com");
        User second = saveUser("b@abc.com");
        register(tokenOf(first), "123-45-67890", "첫 상점").andExpect(status().isCreated());

        register(tokenOf(second), "123-45-67890", "둘째 상점")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.DUPLICATE_BUSINESS_NUM.name()));

        assertThat(userRepository.findById(second.getUid()).orElseThrow().getRole()).isEqualTo(Role.USER);
    }

    @Test
    @DisplayName("사업자번호 형식 위반·누락, 상호명 공백·101자는 400 INVALID_INPUT")
    void register_invalidInput_returns400() throws Exception {
        User user = saveUser("a@abc.com");
        String token = tokenOf(user);

        register(token, "1234567890", "상점").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
        register(token, "123-45-6789", "상점").andExpect(status().isBadRequest());
        register(token, null, "상점").andExpect(status().isBadRequest());
        register(token, "123-45-67890", "  ").andExpect(status().isBadRequest());
        register(token, "123-45-67890", "가".repeat(101)).andExpect(status().isBadRequest());
        register(token, "123-45-67890", "가".repeat(100)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("토큰 없이 판매자 등록을 호출하면 401 UNAUTHORIZED")
    void register_withoutToken_returns401() throws Exception {
        register(null, "123-45-67890", "상점")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }
}
