package com.groupbuying.common.exception;

public class DuplicateRoundException extends BusinessException {
    public DuplicateRoundException() {
        super(ErrorCode.DUPLICATE_ROUND);
    }
}
