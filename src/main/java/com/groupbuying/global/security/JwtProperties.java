package com.groupbuying.global.security;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "jwt")
@Validated
public record JwtProperties(
        @NotBlank(message = "JWT 비밀키는 필수 항목입니다.")
        @Size(min = 32, message = "JWT 비밀키는 최소 32바이트 이상이어야 합니다.")
        String secret,
        @Min(value = 1, message = "만료 시간은 1초 이상이어야 합니다.")
        long expirationTime
){}