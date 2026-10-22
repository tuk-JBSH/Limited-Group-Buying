package com.groupbuying.common.exception;

public class AlreadySellerException extends BusinessException {
    public AlreadySellerException() {
        super(ErrorCode.ALREADY_SELLER);
    }
}
