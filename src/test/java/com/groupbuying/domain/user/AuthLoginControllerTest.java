package com.groupbuying.domain.user;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.user.dto.LoginRequest;
import com.groupbuying.domain.user.dto.SignupRequest;
import com.groupbuying.global.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 가입 → 로그인 전체 흐름을 스프링 컨텍스트와 H2로 검증하는 통합 테스트
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthLoginControllerTest {

    private static final String SIGNUP_URL = "/api/v1/auth/signup";
    private static final String LOGIN_URL = "/api/v1/auth/login";
    private static final String EMAIL = "login@abc.com";
    private static final String PASSWORD = "test1234";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @BeforeEach
    void signUp() throws Exception {
        SignupRequest signup = SignupRequest.builder()
                .email(EMAIL).password(PASSWORD).name("홍길동").build();
        mockMvc.perform(post(SIGNUP_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(signup)))
                .andExpect(status().isCreated());
    }

    private MvcResult login(String email, String password) throws Exception {
        LoginRequest request = LoginRequest.builder().email(email).password(password).build();
        return mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andReturn();
    }

    @Test
    @DisplayName("로그인 성공 -> 200, 유효한 토큰과 만료 시간 반환")
    void login_success_returns200WithValidToken() throws Exception {
        MvcResult result = login(EMAIL, PASSWORD);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String body = result.getResponse().getContentAsString();
        String token = objectMapper.readTree(body).path("data").path("accessToken").asString();
        assertThat(objectMapper.readTree(body).path("success").asBoolean()).isTrue();
        assertThat(objectMapper.readTree(body).path("data").path("tokenType").asString()).isEqualTo("Bearer");
        assertThat(objectMapper.readTree(body).path("data").path("expiresIn").asLong()).isEqualTo(3600L);
        assertThat(jwtTokenProvider.validateToken(token)).isTrue();
        assertThat(jwtTokenProvider.getUid(token)).isNotNull();
    }

    @Test
    @DisplayName("비밀번호가 틀리면 401 INVALID_CREDENTIALS")
    void login_wrongPassword_returns401() throws Exception {
        LoginRequest request = LoginRequest.builder().email(EMAIL).password("wrong-pass1").build();

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_CREDENTIALS.name()));
    }

    @Test
    @DisplayName("없는 이메일도 비밀번호 불일치와 같은 401 응답(코드·메시지 동일)을 준다")
    void login_unknownEmail_returnsSameResponseAsWrongPassword() throws Exception {
        MvcResult wrongPassword = login(EMAIL, "wrong-pass1");
        MvcResult unknownEmail = login("none@abc.com", PASSWORD);

        assertThat(unknownEmail.getResponse().getStatus()).isEqualTo(401);
        assertThat(wrongPassword.getResponse().getStatus()).isEqualTo(401);

        var wrongError = objectMapper.readTree(wrongPassword.getResponse().getContentAsString()).path("error");
        var unknownError = objectMapper.readTree(unknownEmail.getResponse().getContentAsString()).path("error");
        assertThat(unknownError.path("code").asString()).isEqualTo(ErrorCode.INVALID_CREDENTIALS.name());
        assertThat(unknownError.path("code").asString()).isEqualTo(wrongError.path("code").asString());
        assertThat(unknownError.path("message").asString()).isEqualTo(wrongError.path("message").asString());
    }

    @Test
    @DisplayName("비밀번호가 비어 있으면 400 INVALID_INPUT")
    void login_blankPassword_returns400() throws Exception {
        LoginRequest request = LoginRequest.builder().email(EMAIL).password("").build();

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }

    @Test
    @DisplayName("이메일 형식이 아니면 400 INVALID_INPUT")
    void login_invalidEmailFormat_returns400() throws Exception {
        LoginRequest request = LoginRequest.builder().email("not-an-email").password(PASSWORD).build();

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }
}
