package com.groupbuying.global.security;

import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.common.response.ErrorDetail;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAccessDeniedHandler implements AccessDeniedHandler {
    private final ObjectMapper objectMapper;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException, ServletException {
        response.setStatus(ErrorCode.FORBIDDEN_ACCESS.getStatus().value());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        ErrorDetail errorDetail = new ErrorDetail(ErrorCode.FORBIDDEN_ACCESS.name(), ErrorCode.FORBIDDEN_ACCESS.getMessage());
        response.getWriter()
                .write(objectMapper.writeValueAsString(ApiResponse.fail(errorDetail)));

    }
}