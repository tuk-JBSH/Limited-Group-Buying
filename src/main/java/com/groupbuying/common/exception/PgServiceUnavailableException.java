package com.groupbuying.common.exception;

public class PgServiceUnavailableException extends BusinessException {
    public PgServiceUnavailableException() {
        super(ErrorCode.PG_SERVICE_UNAVAILABLE);
    }
}
