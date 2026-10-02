package com.groupbuying.domain.user.dto;

import com.groupbuying.domain.user.User;
import lombok.Getter;
import java.time.LocalDateTime;

@Getter
public class SignupResponse {
    private final Long uid;
    private final String email;
    private final String name;
    private final LocalDateTime createdAt;

    private SignupResponse(Long uid, String email, String name, LocalDateTime createdAt) {
        this.uid = uid;
        this.email = email;
        this.name = name;
        this.createdAt = createdAt;
    }

    public static SignupResponse from(User user) {
        return new SignupResponse(user.getUid(), user.getEmail(), user.getName(), user.getCreatedAt());
    }
}
