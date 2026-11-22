package com.groupbuying.domain.user;

import com.groupbuying.global.security.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 탈퇴 후 슬라이스 3: 탈퇴한 사용자의 로그인과 이미 발급된 토큰을 막는다.
// - 로그인: 원래 이메일은 사라졌고(익명화), 익명 이메일은 무작위 비밀번호라서 INVALID_CREDENTIALS다(AuthService에 별도 확인 없음).
// - 토큰: JwtAuthenticationFilter가 탈퇴한 사용자는 인증을 세팅하지 않아 보호된 API가 401이다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WithdrawnTokenBlockedTest {

    private static final String PASSWORD = "Passw0rd!x";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private EntityManager entityManager;

    private User saveUser(String email, Role role) {
        return userRepository.save(User.builder().email(email).password(passwordEncoder.encode(PASSWORD)).name("홍길동").role(role).build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private ResultActions withdraw(User user) throws Exception {
        ResultActions result = mockMvc.perform(delete("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearer(user)));
        entityManager.flush();
        return result;
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    @Test
    @DisplayName("탈퇴 전에는 로그인되고, 탈퇴 후 원래 이메일로는 INVALID_CREDENTIALS(401)다")
    void login_afterWithdraw_originalEmailFails() throws Exception {
        User user = saveUser("a@abc.com", Role.USER);
        login("a@abc.com", PASSWORD).andExpect(status().isOk());

        withdraw(user).andExpect(status().isOk());

        login("a@abc.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("익명화된 이메일로도 로그인할 수 없다(비밀번호는 아무도 모르는 값)")
    void login_afterWithdraw_anonymizedEmailFails() throws Exception {
        User user = saveUser("a@abc.com", Role.USER);

        withdraw(user).andExpect(status().isOk());

        login("deleted-" + user.getUid() + "@deleted.invalid", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("탈퇴 전에 발급한 토큰은 탈퇴 후 보호된 API에서 401이다(배송지 조회, 배송지 등록, 내 주문 조회)")
    void oldToken_afterWithdraw_isUnauthorized() throws Exception {
        User user = saveUser("a@abc.com", Role.USER);
        String token = bearer(user);
        mockMvc.perform(get("/api/v1/users/addresses").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());

        withdraw(user).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/addresses").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mockMvc.perform(post("/api/v1/users/addresses").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"address\":\"서울\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("탈퇴한 판매자의 토큰으로는 상품 등록·공동구매 개설도 401이다")
    void oldSellerToken_afterWithdraw_cannotCreateProductOrGroupBuying() throws Exception {
        User seller = saveUser("s@abc.com", Role.SELLER);
        String token = bearer(seller);

        withdraw(seller).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/products").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/groupbuyings").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("탈퇴하지 않은 다른 사용자의 토큰은 영향을 받지 않는다")
    void otherUsersToken_isUnaffected() throws Exception {
        User leaving = saveUser("a@abc.com", Role.USER);
        User staying = saveUser("b@abc.com", Role.USER);

        withdraw(leaving).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/addresses").header(HttpHeaders.AUTHORIZATION, bearer(staying)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("존재하지 않는 사용자의 토큰(서명은 유효)도 401이다")
    void tokenOfNonexistentUser_isUnauthorized() throws Exception {
        String token = "Bearer " + jwtTokenProvider.createToken(999_999_999L, Role.USER);

        mockMvc.perform(get("/api/v1/users/addresses").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isUnauthorized());
    }
}
