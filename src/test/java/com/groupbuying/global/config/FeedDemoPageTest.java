package com.groupbuying.global.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 무한 스크롤 시연 페이지(정적 파일): 페이지와 스타일은 로그인 없이 열리고, 데이터 API와 그 밖의 경로는 계속 보호된다.
@SpringBootTest
@AutoConfigureMockMvc
class FeedDemoPageTest {

    @Autowired
    private MockMvc mockMvc;

    private String pageHtml() throws Exception {
        return mockMvc.perform(get("/feed-demo.html")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("시연 페이지는 토큰 없이 200이고 HTML이며 피드 API를 호출하는 코드가 들어 있다")
    void page_isPublic() throws Exception {
        mockMvc.perform(get("/feed-demo.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/api/v1/groupbuyings/feed")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("IntersectionObserver")));
    }

    @Test
    @DisplayName("빌드한 스타일시트(/feed-demo/feed-demo.css)도 토큰 없이 200이고 Preline 토큰 클래스가 들어 있다")
    void stylesheet_isPublic() throws Exception {
        mockMvc.perform(get("/feed-demo/feed-demo.css"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(".bg-layer")));
    }

    @Test
    @DisplayName("페이지가 열려도 데이터 API는 토큰이 없으면 401이다")
    void dataApis_stillRequireLogin() throws Exception {
        mockMvc.perform(get("/api/v1/groupbuyings/feed")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/groupbuyings")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("열어 둔 경로 밖의 정적 파일은 계속 401이다 (범위를 넓히지 않았는지)")
    void otherStaticPaths_stayProtected() throws Exception {
        mockMvc.perform(get("/other.html")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/feed-demo-other.html")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/css/feed-demo.css")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("페이지는 외부 스크립트·스타일을 불러오지 않는다 (로그인 폼이 있는 페이지의 공급망 위험을 줄임)")
    void page_hasNoExternalResources() throws Exception {
        assertThat(pageHtml()).doesNotContainPattern("(?i)(src|href)\\s*=\\s*[\"']\\s*(https?:)?//");
    }

    @Test
    @DisplayName("페이지는 토큰을 브라우저 저장소에 쓰지 않고, 서버에서 받은 문자열을 innerHTML로 넣지 않는다")
    void page_keepsTokenInMemory_andAvoidsInnerHtml() throws Exception {
        String html = pageHtml();

        assertThat(html).doesNotContain("localStorage").doesNotContain("sessionStorage").doesNotContain("document.cookie");
        assertThat(html).doesNotContain("innerHTML").doesNotContain("insertAdjacentHTML").doesNotContain("outerHTML");
    }
}
