package com.groupbuying.common.exception;

import java.util.logging.Level;
import java.util.logging.Logger;

public class DuplicateEmailException extends BusinessException {
    public DuplicateEmailException() {
        super(ErrorCode.DUPLICATE_EMAIL);
    }
}
