package com.groupbuying.domain.user;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.domain.user.dto.WithdrawResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class UserController {
    private final UserWithdrawalService userWithdrawalService;

    @DeleteMapping("/api/v1/users/me")
    public ResponseEntity<ApiResponse<WithdrawResponse>> withdraw(@AuthenticationPrincipal Long uid) {
        WithdrawResponse res = userWithdrawalService.withdraw(uid);
        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(res));
    }
}
