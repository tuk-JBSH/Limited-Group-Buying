package com.groupbuying.domain.user;

import com.groupbuying.common.exception.DuplicateEmailException;
import com.groupbuying.domain.user.dto.SignupRequest;
import com.groupbuying.domain.user.dto.SignupResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 가입 정보: email, password, name
@Service
@RequiredArgsConstructor // 필드 선언 시 생성자 주입
public class UserService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    private void checkEmail(String email) {
        if(userRepository.existsByEmail(email))
            throw new DuplicateEmailException();
    }

    // 응답 DTO 반환
    @Transactional
    public SignupResponse signup(SignupRequest signupRequest) {
        checkEmail(signupRequest.getEmail());

        User user = User.builder()
                .email(signupRequest.getEmail())
                .password(passwordEncoder.encode(signupRequest.getPassword()))
                .name(signupRequest.getName()).build();

        User saved = null;
        try {
            saved = userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateEmailException();
        }
        return SignupResponse.from(saved);
    }
}
