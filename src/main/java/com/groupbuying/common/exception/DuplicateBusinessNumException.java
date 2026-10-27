package com.groupbuying.common.exception;

public class DuplicateBusinessNumException extends BusinessException {
    public DuplicateBusinessNumException() {
        super(ErrorCode.DUPLICATE_BUSINESS_NUM);
    }
}
