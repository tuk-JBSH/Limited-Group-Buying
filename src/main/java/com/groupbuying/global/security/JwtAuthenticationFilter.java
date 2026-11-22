package com.groupbuying.global.security;

import com.groupbuying.domain.user.Role;
import com.groupbuying.domain.user.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;

/*
    API 명세 §1.1 기본 정보

    인증 방식: Authorization: Bearer <JWT_TOKEN> (인증 필요 API 대상)
    인증 기반 본인 리소스 조회: … 서버는 보안 컨텍스트(JWT)의 uid를 확인하여 요청자 본인의 데이터만 필터링합니다.

    상태 코드 §1.4
    | 401 Unauthorized | 인증 실패 | 토큰 미제출 또는 만료/유효하지 않은 토큰 |

    토큰 정책 §2.2: 인증이 필요한 API에서 토큰이 없거나 만료·위조된 경우 401을 ApiResponse 형식으로 응답한다.
     subject는 uid만 담는다.
 */

@RequiredArgsConstructor
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String AUTHENTICATION_SCHEME = "Bearer ";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = extractToken(request.getHeader(AUTHORIZATION_HEADER));
        boolean isValidate = jwtTokenProvider.validateToken(header); // if header == null -> false
        if(isValidate) {
            Long uid = jwtTokenProvider.getUid(header);
            if(userRepository.existsByUidAndDeletedAtIsNull(uid)){
                Role role = jwtTokenProvider.getRole(header);
                UsernamePasswordAuthenticationToken authentication
                        = new UsernamePasswordAuthenticationToken
                        (uid, null, Collections.singleton(new SimpleGrantedAuthority("ROLE_" + role)));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        filterChain.doFilter(request, response);
    }

    private String extractToken(String header) {
        if (header != null && header.startsWith(AUTHENTICATION_SCHEME)) {
            return header.substring(AUTHENTICATION_SCHEME.length());
        }
        else return null;
    }
}
