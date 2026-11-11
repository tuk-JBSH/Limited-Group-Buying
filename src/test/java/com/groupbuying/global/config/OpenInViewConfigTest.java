package com.groupbuying.global.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

// OSIV(Open Session In View)가 켜져 있으면 HTTP 요청이 끝날 때까지 DB 커넥션을 쥐어서,
// 트랜잭션 밖에서 PG를 기다려도 커넥션이 반납되지 않는다(결제 폭주 시 조회까지 막힘, docs/troubleshooting/level_1.md Case 8).
// 테스트용 설정과 운영 설정이 별개 파일이라 둘 다 검사한다.
@SpringBootTest
class OpenInViewConfigTest {

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("테스트 설정: OSIV 인터셉터가 등록되지 않는다 (spring.jpa.open-in-view=false)")
    void interceptorNotRegistered() {
        assertThat(context.getBeanNamesForType(OpenEntityManagerInViewInterceptor.class)).isEmpty();
    }

    @Test
    @DisplayName("운영 설정(src/main/resources/application.yml)에도 open-in-view: false가 주석 아닌 줄로 있다")
    void mainConfigDisablesOpenInView() throws IOException {
        String yml = Files.readString(Path.of("src/main/resources/application.yml"));

        assertThat(yml.lines().map(String::strip).filter(line -> !line.startsWith("#")))
                .contains("open-in-view: false");
    }
}
