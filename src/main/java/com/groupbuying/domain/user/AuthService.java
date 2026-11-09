package com.groupbuying.domain.user;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.user.dto.LoginRequest;
import com.groupbuying.domain.user.dto.LoginResponse;
import com.groupbuying.global.security.JwtProperties;
import com.groupbuying.global.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor // 필드 선언 시 생성자 주입
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtProperties jwtProperties;

    private User getUserByEmail(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
    }

    private void matchPassword(String raw, String hash) {
        if (!passwordEncoder.matches(raw, hash)) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
    }

    // 응답 DTO 반환
    // 로그인: 로그인 요청 -> Password 비교 -> 토큰 생성 -> 토큰 및 만료시간 반환
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest loginRequest) {
        String email = loginRequest.getEmail();
        String password = loginRequest.getPassword();
        // 사용자가 입력한 raw password와 해시를 비교
        User userDetails = getUserByEmail(email);
        long uid = userDetails.getUid();
        Role role = userDetails.getRole();

        matchPassword(password, userDetails.getPassword());
        // 효율: pw 비교 후 토큰 생성.

        String token = jwtTokenProvider.createToken(uid, role);
        long expiresIn = jwtProperties.expirationTime();

        return LoginResponse.of(token, expiresIn);
    }
}
