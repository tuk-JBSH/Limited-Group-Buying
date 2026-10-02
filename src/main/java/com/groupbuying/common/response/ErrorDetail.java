package com.groupbuying.common.response;

import lombok.Getter;

import java.time.LocalDateTime;

@Getter
public class ErrorDetail {
    private final String code;
    private final String message;
    private final LocalDateTime timestamp;

    public ErrorDetail(String code, String message){
        this.code = code;
        this.message = message;
        this.timestamp = LocalDateTime.now();
    }

}
