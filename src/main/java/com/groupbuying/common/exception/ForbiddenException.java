package com.groupbuying.common.exception;

public class ForbiddenException extends BusinessException {
    public ForbiddenException() {
        super(ErrorCode.FORBIDDEN_ACCESS);
    }
}
