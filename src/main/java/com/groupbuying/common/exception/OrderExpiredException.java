package com.groupbuying.common.exception;

public class OrderExpiredException extends BusinessException {
    public OrderExpiredException() {
        super(ErrorCode.ORDER_EXPIRED);
    }
}
