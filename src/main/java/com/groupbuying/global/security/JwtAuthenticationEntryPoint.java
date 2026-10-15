package com.groupbuying.global.security;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.common.response.ErrorDetail;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

/*
    상태 코드 §1.4: 401 Unauthorized — 인증 실패 — 토큰 미제출 또는 만료/유효하지 않은 토큰
    토큰 정책 §2.2: 인증이 필요한 API에서 토큰이 없거나 만료·위조된 경우 401을 ApiResponse 형식으로 응답한다.
    응답 포맷 §1.3: { "success": false, "data": null, "error": { "code": "...", "message": "...", "timestamp": "..." } }
    에러 코드 §6: UNAUTHORIZED, 인증이 필요합니다.(401)
 */

@Component
@RequiredArgsConstructor
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private final ObjectMapper objectMapper;

    // 인증 실패 처리
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException) throws IOException, ServletException {
        // 응답설정
        response.setStatus(ErrorCode.UNAUTHORIZED.getStatus().value());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        ErrorDetail errorDetail = new ErrorDetail(ErrorCode.UNAUTHORIZED.name(), ErrorCode.UNAUTHORIZED.getMessage());
        response.getWriter()
                .write(objectMapper.writeValueAsString(ApiResponse.fail(errorDetail)));


    }
}
