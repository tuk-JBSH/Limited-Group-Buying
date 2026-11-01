package com.groupbuying.global.config;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.user.Role;
import com.groupbuying.global.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 경로별 권한 규칙(SecurityConfig)을 검증한다.
// 대상 컨트롤러가 아직 없어도 인가 단계는 컨트롤러보다 앞이라 401/403 판단은 확인할 수 있다.
@SpringBootTest
@AutoConfigureMockMvc
class SecurityAuthorizationTest {

    private static final String PRODUCTS = "/api/v1/products";
    private static final String SELLERS = "/api/v1/users/sellers";
    private static final String GROUP_BUYINGS = "/api/v1/groupbuyings";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String bearer(Role role) {
        return "Bearer " + jwtTokenProvider.createToken(1L, role);
    }

    private int statusOf(String url, String authorization) throws Exception {
        var request = post(url).contentType(MediaType.APPLICATION_JSON).content("{}");
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("USER 역할로 상품 등록 경로를 호출하면 403 FORBIDDEN_ACCESS (ApiResponse 형식)")
    void products_withUserRole_returns403() throws Exception {
        mockMvc.perform(post(PRODUCTS)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.USER))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()))
                .andExpect(jsonPath("$.error.message").value(ErrorCode.FORBIDDEN_ACCESS.getMessage()));
    }

    @Test
    @DisplayName("토큰 없이 상품 등록 경로를 호출하면 403이 아니라 401 UNAUTHORIZED")
    void products_withoutToken_returns401() throws Exception {
        mockMvc.perform(post(PRODUCTS).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("SELLER 역할은 상품 등록 경로의 권한 검사를 통과한다 (401/403이 아니다)")
    void products_withSellerRole_passesAuthorization() throws Exception {
        assertThat(statusOf(PRODUCTS, bearer(Role.SELLER))).isNotIn(401, 403);
    }

    @Test
    @DisplayName("판매자 등록 경로는 토큰이 없으면 401")
    void sellers_withoutToken_returns401() throws Exception {
        mockMvc.perform(post(SELLERS).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("판매자 등록 경로는 USER 역할도 호출할 수 있다 (권한 거절이 아니다)")
    void sellers_withUserRole_isNotRejected() throws Exception {
        assertThat(statusOf(SELLERS, bearer(Role.USER))).isNotIn(401, 403);
    }

    @Test
    @DisplayName("공동구매 개설(POST)은 USER 역할이면 서비스에 닿기 전에 시큐리티 규칙이 403으로 막는다")
    void groupBuyings_post_withUserRole_isForbiddenBySecurityRule() throws Exception {
        mockMvc.perform(post(GROUP_BUYINGS)
                        .header(HttpHeaders.AUTHORIZATION, bearer(Role.USER))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.FORBIDDEN_ACCESS.name()));
    }

    @Test
    @DisplayName("공동구매 개설(POST)은 SELLER 역할이면 권한 검사를 통과한다 (빈 본문이라 400)")
    void groupBuyings_post_withSellerRole_passesAuthorization() throws Exception {
        assertThat(statusOf(GROUP_BUYINGS, bearer(Role.SELLER))).isNotIn(401, 403);
    }

    @Test
    @DisplayName("공동구매 조회(GET)는 USER 역할도 막히지 않는다 (메서드별 규칙: POST만 SELLER 전용)")
    void groupBuyings_get_withUserRole_isNotForbidden() throws Exception {
        int statusCode = mockMvc.perform(get(GROUP_BUYINGS).header(HttpHeaders.AUTHORIZATION, bearer(Role.USER)))
                .andReturn().getResponse().getStatus();

        assertThat(statusCode).isNotIn(401, 403);
    }
}
