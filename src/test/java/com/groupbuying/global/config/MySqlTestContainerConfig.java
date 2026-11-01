package com.groupbuying.global.config;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.testcontainers.mysql.MySQLContainer;

// 통합 테스트용 MySQL 컨테이너. 패키지 스캔으로 모든 @SpringBootTest에 적용되며,
// 컨테이너는 JVM당 한 번만 띄워 컨텍스트들이 공유한다(@ServiceConnection이 접속 정보를 자동 연결).
@Configuration(proxyBeanMethods = false)
public class MySqlTestContainerConfig {

    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.0")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci");

    static {
        MYSQL.start();
    }

    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return MYSQL;
    }
}
