package com.groupbuying.domain.user.dto;

import com.groupbuying.domain.user.User;
import lombok.Getter;
import java.time.LocalDateTime;

@Getter
public class WithdrawResponse {
    private final LocalDateTime withdrawnAt;

    private WithdrawResponse(LocalDateTime withdrawnAt) {
        this.withdrawnAt = withdrawnAt;
    }

    public static WithdrawResponse from(User user) {
        return new WithdrawResponse(user.getDeletedAt());
    }
}
