package com.groupbuying.domain.user;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.user.dto.SignupRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("회원가입 성공 -> 201 return")
    void signup_success_returns201() throws Exception {
        SignupRequest signupRequest = SignupRequest.builder()
                .email("abc@abc.com").password("test1234").name("test").build();
        String json = objectMapper.writeValueAsString(signupRequest);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.uid").exists())
                .andExpect(jsonPath("$.data.uid").isNumber())
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.name").value("test"))

                .andDo(print());
    }

    @Test
    @DisplayName("이메일 중복 -> 409")
    void signup_duplicateEmail_returns409() throws Exception {
        SignupRequest signupRequest = SignupRequest.builder()
                .email("abc@abc.com").password("test1234").name("test").build();
        String json = objectMapper.writeValueAsString(signupRequest);

        mockMvc.perform(
                MockMvcRequestBuilders.post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON).content(json)
        ).andExpect(status().isCreated());

        signupRequest = SignupRequest.builder()
                .email("abc@abc.com").password("test12345").name("testtest").build();

        json = objectMapper.writeValueAsString(signupRequest);
        mockMvc.perform(
                        MockMvcRequestBuilders.post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON).content(json)
                )
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.data.uid").doesNotExist())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.DUPLICATE_EMAIL.name()))
                .andDo(print());
    }

    @Test
    @DisplayName("비밀번호 형식 위반 -> 400")
    void signup_invalidPassword_returns400() throws Exception {
        SignupRequest signupRequest = SignupRequest.builder()
                .email("abc@abc.com").password("testtest").name("test").build();
        String json = objectMapper.writeValueAsString(signupRequest);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data.uid").doesNotExist())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()))
                .andDo(print());
    }

    @Test
    @DisplayName("깨진 JSON -> 400")
    void signup_malformedJson_returns400() throws Exception {
        SignupRequest signupRequest = SignupRequest.builder()
                .email("abc@abc.com").password("test1234").name("test").build();
        String json = objectMapper.writeValueAsString(signupRequest)
                .replace('{', '}'); // 여는 중괄호를 바꿔서 JSON 문법을 깨뜨림

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data.uid").doesNotExist())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()))
                .andDo(print());
    }
}