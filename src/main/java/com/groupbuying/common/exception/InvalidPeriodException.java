package com.groupbuying.common.exception;

public class InvalidPeriodException extends BusinessException {
    public InvalidPeriodException() {
        super(ErrorCode.INVALID_PERIOD);
    }
}
