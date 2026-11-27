package com.groupbuying.global.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

// 저장소에 있는 값으로 서버가 뜨면 누구나 토큰을 위조할 수 있으므로, 운영 설정(main)에는 JWT 비밀키 기본값이 없어야 한다.
class JwtSecretRequiredTest {

    @Configuration
    @EnableConfigurationProperties(JwtProperties.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
            .withPropertyValues("jwt.expiration-time=3600");

    @Test
    @DisplayName("main의 application.yml은 JWT_SECRET에 기본값을 두지 않는다")
    void mainConfig_hasNoDefaultSecret() throws IOException {
        String yml = Files.readString(Path.of("src/main/resources/application.yml"));

        assertThat(yml).contains("secret: ${JWT_SECRET}").doesNotContain("${JWT_SECRET:");
    }

    @Test
    @DisplayName("JWT_SECRET이 없으면 설정 검증에 걸려 기동이 실패한다")
    void withoutSecret_startupFails() {
        runner.withPropertyValues("jwt.secret=${JWT_SECRET_NOT_SET}")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("32자 이상의 비밀키를 주면 기동한다")
    void withSecret_startsUp() {
        runner.withPropertyValues("jwt.secret=0123456789012345678901234567890123456789")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
