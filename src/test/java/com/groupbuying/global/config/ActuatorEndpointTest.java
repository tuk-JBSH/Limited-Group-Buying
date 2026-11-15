package com.groupbuying.global.config;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 모니터링(Actuator)의 노출 범위: health만 공개, metrics는 로그인 필요, 그 밖의 엔드포인트는 노출하지 않는다.
// 같은 테스트에서 API 문서(springdoc)가 정상 출력되는지도 확인한다(라이브러리·Boot 버전을 올린 뒤의 회귀 방지).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ActuatorEndpointTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String bearer() {
        Long uid = userRepository.save(User.builder().email("m@abc.com").password("hashed").name("모니터").build()).getUid();
        return "Bearer " + jwtTokenProvider.createToken(uid, Role.USER);
    }

    @Test
    @DisplayName("/actuator/health는 토큰 없이 200이고 DB 연결까지 검사해 UP을 돌려준다(상세 정보는 숨김)")
    void health_isPublic_andChecksDatabase() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    @DisplayName("/actuator/health/liveness 같은 하위 경로도 토큰 없이 열린다")
    void healthSubPath_isPublic() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("/actuator/metrics는 토큰 없이 401")
    void metrics_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("토큰이 있으면 /actuator/metrics가 풀·JVM·HTTP 지표 이름을 돌려준다")
    void metrics_withToken_listsCoreMetrics() throws Exception {
        mockMvc.perform(get("/actuator/metrics").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names", hasItems(
                        "hikaricp.connections.active", "hikaricp.connections.pending",
                        "jvm.memory.used", "process.cpu.usage", "http.server.requests")));
    }

    @Test
    @DisplayName("풀 지표는 값을 읽을 수 있다(최대 연결 수는 설정한 풀 크기)")
    void hikariMetric_hasValue() throws Exception {
        mockMvc.perform(get("/actuator/metrics/hikaricp.connections.max").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements[0].value").isNumber());
    }

    @Test
    @DisplayName("노출하지 않은 엔드포인트(env, beans 등)는 토큰이 있어도 404")
    void unexposedEndpoints_return404() throws Exception {
        String token = bearer();
        mockMvc.perform(get("/actuator/env").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isNotFound());
        mockMvc.perform(get("/actuator/beans").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("API 문서(/api-docs)는 토큰 없이 열리고 OpenAPI 3 형식이며 우리 경로가 들어 있다")
    void apiDocs_isServed() throws Exception {
        mockMvc.perform(get("/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").value(org.hamcrest.Matchers.startsWith("3.")))
                .andExpect(jsonPath("$.paths['/api/v1/groupbuyings']").exists());
    }
}
