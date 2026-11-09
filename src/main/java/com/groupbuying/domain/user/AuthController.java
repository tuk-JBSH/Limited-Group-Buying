package com.groupbuying.domain.user;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.domain.user.dto.LoginRequest;
import com.groupbuying.domain.user.dto.LoginResponse;
import com.groupbuying.domain.user.dto.SignupRequest;
import com.groupbuying.domain.user.dto.SignupResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// POST /api/v1/auth/signup 요청을 받는 컨트롤러 작성.
// 요청 "본문"을 SignupRequest로 받고, 검증 어노테이션이 실제로 동작하게 함.
// UserService.signup을 호출하고, 결과를 ApiResponse에 담아 201 Created로 응답.

@RestController
@RequiredArgsConstructor
public class AuthController {
    private final UserService userService;
    private final AuthService authService;

    @PostMapping("/api/v1/auth/signup")
    public ResponseEntity<ApiResponse<SignupResponse>> signup(
            @Valid @RequestBody SignupRequest signupRequest
    ) {
        SignupResponse signupResponse = userService.signup(signupRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(signupResponse));
    }

    @PostMapping("/api/v1/auth/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @Valid @RequestBody LoginRequest loginRequest
    ) {
        LoginResponse loginResponse = authService.login(loginRequest);
        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(loginResponse));
    }
}