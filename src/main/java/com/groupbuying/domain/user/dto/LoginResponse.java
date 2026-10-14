package com.groupbuying.domain.user.dto;

import lombok.Getter;

@Getter
public class LoginResponse {
    private final String accessToken;
    private final String tokenType = "Bearer";
    private final long expiresIn;

    private LoginResponse(String accessToken, long expiresIn) {
        this.accessToken = accessToken;
        this.expiresIn = expiresIn;
    }

    public static LoginResponse of(String accessToken, long expiresIn) {
        return new LoginResponse(accessToken, expiresIn);
    }
}
