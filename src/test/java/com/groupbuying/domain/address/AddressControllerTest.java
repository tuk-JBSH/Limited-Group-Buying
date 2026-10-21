package com.groupbuying.domain.address;

import com.groupbuying.domain.user.Role;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.address.dto.AddressRegisterRequest;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 인증 → 컨트롤러 → 서비스 → H2 전체 흐름을 검증하는 통합 테스트
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AddressControllerTest {

    private static final String URL = "/api/v1/users/addresses";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private Long saveUser(String email) {
        User user = User.builder().email(email).password("hashed").name("테스트").build();
        return userRepository.save(user).getUid();
    }

    private String bearer(Long uid) {
        return "Bearer " + jwtTokenProvider.createToken(uid, Role.USER);
    }

    private ResultActions register(Long uid, String address) throws Exception {
        String body = objectMapper.writeValueAsString(AddressRegisterRequest.builder().address(address).build());
        return mockMvc.perform(post(URL)
                .header(HttpHeaders.AUTHORIZATION, bearer(uid))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions list(Long uid) throws Exception {
        return mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, bearer(uid)));
    }

    @Test
    @DisplayName("배송지 등록 -> 201, addressNum과 address를 응답하고 uid는 노출하지 않는다")
    void register_returns201WithoutUid() throws Exception {
        Long uid = saveUser("a@abc.com");

        register(uid, "서울특별시 강남구 테헤란로 123 4층")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.addressNum").isNumber())
                .andExpect(jsonPath("$.data.address").value("서울특별시 강남구 테헤란로 123 4층"))
                .andExpect(jsonPath("$.data.uid").doesNotExist());
    }

    @Test
    @DisplayName("주소가 공백이면 400 INVALID_INPUT")
    void register_blankAddress_returns400() throws Exception {
        Long uid = saveUser("a@abc.com");

        register(uid, "   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }

    @Test
    @DisplayName("주소가 255자를 넘으면 400 INVALID_INPUT, 255자는 허용")
    void register_addressLength_boundary() throws Exception {
        Long uid = saveUser("a@abc.com");

        register(uid, "a".repeat(255)).andExpect(status().isCreated());
        register(uid, "a".repeat(256))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }

    @Test
    @DisplayName("address 필드가 없는 요청은 400 INVALID_INPUT")
    void register_missingAddressField_returns400() throws Exception {
        Long uid = saveUser("a@abc.com");

        mockMvc.perform(post(URL)
                        .header(HttpHeaders.AUTHORIZATION, bearer(uid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_INPUT.name()));
    }

    @Test
    @DisplayName("토큰 없이 등록·목록을 호출하면 401 UNAUTHORIZED")
    void withoutToken_returns401() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"address\":\"주소\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
        mockMvc.perform(get(URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("유효한 토큰이지만 존재하지 않는 사용자의 uid면 등록은 401 UNAUTHORIZED")
    void register_tokenOfUnknownUser_returns401() throws Exception {
        register(987654321L, "주소")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.name()));
    }

    @Test
    @DisplayName("등록한 배송지가 없으면 200과 빈 배열")
    void list_empty_returnsEmptyArray() throws Exception {
        Long uid = saveUser("a@abc.com");

        list(uid)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @DisplayName("목록은 등록한 순서(addressNum 오름차순)로 나온다")
    void list_isOrderedByRegistration() throws Exception {
        Long uid = saveUser("a@abc.com");
        register(uid, "첫 번째 주소").andExpect(status().isCreated());
        register(uid, "두 번째 주소").andExpect(status().isCreated());
        register(uid, "세 번째 주소").andExpect(status().isCreated());

        list(uid)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].address").value("첫 번째 주소"))
                .andExpect(jsonPath("$.data[1].address").value("두 번째 주소"))
                .andExpect(jsonPath("$.data[2].address").value("세 번째 주소"))
                .andExpect(jsonPath("$.data[0].uid").doesNotExist());
    }

    @Test
    @DisplayName("다른 사용자의 배송지는 목록에 보이지 않는다 (본인 것만 조회)")
    void list_isolatedPerUser() throws Exception {
        Long userA = saveUser("a@abc.com");
        Long userB = saveUser("b@abc.com");
        register(userA, "A의 주소 1").andExpect(status().isCreated());
        register(userA, "A의 주소 2").andExpect(status().isCreated());
        register(userB, "B의 주소").andExpect(status().isCreated());

        list(userA)
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].address").value("A의 주소 1"))
                .andExpect(jsonPath("$.data[1].address").value("A의 주소 2"));
        list(userB)
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].address").value("B의 주소"));
    }
}
