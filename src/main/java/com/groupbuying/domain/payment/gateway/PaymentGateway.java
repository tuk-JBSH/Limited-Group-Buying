package com.groupbuying.domain.payment.gateway;

import com.groupbuying.domain.payment.PgProvider;

public interface PaymentGateway {
    // 실패하면(통신 실패, 타임아웃, 거절) PgServiceUnavailableException
    Long approvePayment(PgProvider pgProvider, int amount);
}
