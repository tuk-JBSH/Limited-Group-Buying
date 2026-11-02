package com.groupbuying.common.exception;

public class ExceededMaxQuantityException extends BusinessException {
    public ExceededMaxQuantityException() {
        super(ErrorCode.EXCEEDED_MAX_QUANTITY);
    }
}
