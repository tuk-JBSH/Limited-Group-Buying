package com.groupbuying.common.exception;

public class AlreadyProcessedOrderException extends BusinessException {
    public AlreadyProcessedOrderException() {
        super(ErrorCode.ALREADY_PROCESSED_ORDER);
    }
}
