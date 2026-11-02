package com.groupbuying.common.exception;

public class OutOfStockException extends BusinessException {
    public OutOfStockException() {
        super(ErrorCode.OUT_OF_STOCK);
    }
}
