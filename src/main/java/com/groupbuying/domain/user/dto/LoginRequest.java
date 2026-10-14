package com.groupbuying.domain.user.dto;

/*
API 명세 §2.2 [POST] 로그인 (F-AUTH-01) (api_specification.md)

Endpoint: POST /api/v1/auth/login
설명: 이메일/비밀번호로 로그인하고 인증 토큰을 발급받습니다.
Request Body:
{ "email": "buyer1@example.com", "password": "Password123!" }
Response (200 OK): data에 accessToken, tokenType(Bearer), expiresIn(3600)
실패 응답: 400 INVALID_INPUT, 401 INVALID_CREDENTIALS
토큰 정책 (2026-10-10 결정): … INVALID_CREDENTIALS는 이메일 없음과 비밀번호 불일치를 구분하지 않고 같은 응답을 준다 (계정 존재 여부 노출 방지).
 */

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@Builder
@AllArgsConstructor
public class LoginRequest {
    @Email
    @NotBlank
    private String email;

    @NotBlank
    private String password;

}