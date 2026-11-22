package com.groupbuying.global.security;

import com.groupbuying.domain.user.Role;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import com.groupbuying.common.exception.ErrorCode;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// JWT 필터 + 인증 진입점 + SecurityConfig 연결을 실제 필터 체인으로 검증하는 통합 테스트
@SpringBootTest
@AutoConfigureMockMvc
@Transactional   // 필터가 사용자 존재·탈퇴 여부를 DB에서 확인하므로, 토큰의 uid는 실제 사용자여야 한다(테스트마다 롤백)
@Import(JwtAuthenticationIntegrationTest.ProtectedTestController.class)   // 중첩 클래스는 컴포넌트 스캔에서 제외되므로 직접 등록
class JwtAuthenticationIntegrationTest {

    private static final String PROTECTED_URL = "/api/v1/test/me";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private UserRepository userRepository;

    private User savedUser(String email, Role role) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").role(role).build());
    }

    // 테스트에서만 존재하는 보호된 엔드포인트: 인증된 uid를 그대로 돌려준다
    @RestController
    static class ProtectedTestController {
        @GetMapping(PROTECTED_URL)
        Long me(@AuthenticationPrincipal Long uid) {
            return uid;
        }

        @GetMapping("/api/v1/test/authorities")
        java.util.List<String> authorities(org.springframework.security.core.Authentication authentication) {
            return authentication.getAuthorities().stream().map(a -> a.getAuthority()).toList();
        }
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private void assertUnauthorized(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()))
                .andExpect(jsonPath("$.error.message").value(ErrorCode.UNAUTHORIZED.getMessage()));
    }

    @Test
    @DisplayName("토큰 없이 보호된 경로에 접근하면 401 UNAUTHORIZED (ApiResponse 형식)")
    void protectedPath_withoutToken_returns401() throws Exception {
        assertUnauthorized(mockMvc.perform(get(PROTECTED_URL)));
    }

    @Test
    @DisplayName("유효한 토큰이면 인증되고, 컨트롤러가 토큰의 uid를 받는다")
    void protectedPath_withValidToken_passesWithUid() throws Exception {
        User user = savedUser("valid@abc.com", Role.USER);
        String token = jwtTokenProvider.createToken(user.getUid(), Role.USER);

        mockMvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(String.valueOf(user.getUid())));
    }

    @Test
    @DisplayName("다른 비밀키로 서명한 토큰은 401")
    void protectedPath_withForgedToken_returns401() throws Exception {
        SecretKey otherKey = Keys.hmacShaKeyFor(
                "other_secret_key_minimum_32_bytes_long_for_hs256".getBytes(StandardCharsets.UTF_8));
        String forged = Jwts.builder().subject("42")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(otherKey).compact();

        assertUnauthorized(mockMvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, bearer(forged))));
    }

    @Test
    @DisplayName("만료된 토큰은 401")
    void protectedPath_withExpiredToken_returns401() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
        String expired = Jwts.builder().subject("42")
                .issuedAt(new Date(System.currentTimeMillis() - 7_200_000))
                .expiration(new Date(System.currentTimeMillis() - 3_600_000))
                .signWith(key).compact();

        assertUnauthorized(mockMvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, bearer(expired))));
    }

    @Test
    @DisplayName("형식이 깨진 토큰은 401")
    void protectedPath_withMalformedToken_returns401() throws Exception {
        assertUnauthorized(mockMvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, bearer("not-a-jwt"))));
    }

    @Test
    @DisplayName("Bearer 접두어가 없는 헤더는 토큰으로 인정하지 않아 401")
    void protectedPath_withoutBearerPrefix_returns401() throws Exception {
        String token = jwtTokenProvider.createToken(42L, Role.USER);

        assertUnauthorized(mockMvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, token)));
    }

    @Test
    @DisplayName("공개 경로는 토큰이 없어도 필터에서 막히지 않는다 (가입 요청이 401이 아님)")
    void publicPath_withoutToken_isNotBlocked() throws Exception {
        // 본문이 비어 있으므로 400이어야 한다. 401이면 필터/진입점이 공개 경로를 막고 있다는 뜻
        mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("공개 경로에 잘못된 토큰을 보내도 필터가 예외를 던지지 않고 통과시킨다")
    void publicPath_withGarbageToken_isNotBlocked() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .header(HttpHeaders.AUTHORIZATION, bearer("garbage"))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("swagger 문서 경로는 토큰 없이 접근할 수 있다")
    void swagger_withoutToken_isNotUnauthorized() throws Exception {
        int statusCode = mockMvc.perform(get("/swagger-ui.html")).andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(statusCode).isNotEqualTo(401).isNotEqualTo(403);
    }

    @Test
    @DisplayName("인증된 요청이 매핑되지 않은 경로로 가면 500이 아니라 404 RESOURCE_NOT_FOUND")
    void authenticatedRequest_toUnmappedPath_returns404() throws Exception {
        User user = savedUser("unmapped@abc.com", Role.USER);
        String token = jwtTokenProvider.createToken(user.getUid(), Role.USER);

        mockMvc.perform(get("/api/v1/no-such-path").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.RESOURCE_NOT_FOUND.name()));
    }

    @Test
    @DisplayName("지원하지 않는 HTTP 메서드는 500이 아니라 405 NOT_SUPPORTED_HTTP_METHOD")
    void unsupportedMethod_returns405() throws Exception {
        mockMvc.perform(get("/api/v1/auth/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.NOT_SUPPORTED_HTTP_METHOD.name()));
    }

    @Test
    @DisplayName("토큰의 role 클레임이 시큐리티 권한(ROLE_*)으로 설정된다")
    void filter_setsAuthoritiesFromRoleClaim() throws Exception {
        User normal = savedUser("normal@abc.com", Role.USER);
        User seller = savedUser("seller@abc.com", Role.SELLER);
        mockMvc.perform(get("/api/v1/test/authorities")
                        .header(HttpHeaders.AUTHORIZATION, bearer(jwtTokenProvider.createToken(normal.getUid(), Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0]").value("ROLE_USER"));

        mockMvc.perform(get("/api/v1/test/authorities")
                        .header(HttpHeaders.AUTHORIZATION, bearer(jwtTokenProvider.createToken(seller.getUid(), Role.SELLER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("ROLE_SELLER"));
    }

    @Test
    @DisplayName("role 클레임이 없거나 알 수 없는 토큰은 서버 오류가 아니라 401 UNAUTHORIZED")
    void protectedPath_withInvalidRoleClaim_returns401() throws Exception {
        SecretKey key = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
        String withoutRole = Jwts.builder().subject("42")
                .issuedAt(new Date()).expiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(key).compact();
        String unknownRole = Jwts.builder().subject("42").claim("role", "ADMIN")
                .issuedAt(new Date()).expiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(key).compact();

        assertUnauthorized(mockMvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, bearer(withoutRole))));
        assertUnauthorized(mockMvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, bearer(unknownRole))));
    }
}
