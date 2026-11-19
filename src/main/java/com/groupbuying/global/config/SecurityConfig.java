package com.groupbuying.global.config;

import com.groupbuying.global.security.JwtAccessDeniedHandler;
import com.groupbuying.global.security.JwtAuthenticationEntryPoint;
import com.groupbuying.global.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/*
    메서드 1: 필터 체인 빈  → 허용 규칙 + CSRF + 세션 정책
    메서드 2: 인코더 빈     → BCrypt 객체 생성
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    // 경로는 application.yml의 springdoc 설정(swagger-ui.path, api-docs.path)과 맞춰야 함
    private static final String[] SWAGGER_PATHS = {"/swagger-ui.html", "/swagger-ui/**", "/api-docs/**"};
    private static final String[] API_PUBLIC_PATHS = {"/api/v1/auth/**"};
    private static final String[] ACTUATOR_PATHS = {"/actuator/health", "/actuator/health/**"};
    private static final String[] FEED_FRONT_PATHS = {"/feed-demo.html", "/feed-demo/**"};
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
    private final JwtAccessDeniedHandler jwtAccessDeniedHandler;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        http.csrf(csrf -> csrf.disable())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint(jwtAuthenticationEntryPoint)
                        .accessDeniedHandler(jwtAccessDeniedHandler))
                .authorizeHttpRequests((authorizeHttpRequests) ->
                        authorizeHttpRequests
                                .requestMatchers(HttpMethod.POST, "/api/v1/products").hasRole("SELLER")
                                .requestMatchers(HttpMethod.POST,"/api/v1/groupbuyings").hasRole("SELLER")
                                .requestMatchers(SWAGGER_PATHS).permitAll()
                                .requestMatchers(API_PUBLIC_PATHS).permitAll()
                                .requestMatchers(ACTUATOR_PATHS).permitAll() // ALB 헬스체크
                                .requestMatchers(FEED_FRONT_PATHS).permitAll() // 무한 스크롤 FEED
                                .requestMatchers("/").permitAll() // root
                                .anyRequest().authenticated()
                )
                .sessionManagement(sessionManagement ->
                        sessionManagement.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                );
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

}
