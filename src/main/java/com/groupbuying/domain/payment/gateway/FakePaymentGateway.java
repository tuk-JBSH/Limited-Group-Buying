package com.groupbuying.domain.payment.gateway;

import com.groupbuying.domain.payment.PgProvider;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

@Component
public class FakePaymentGateway implements PaymentGateway {
    private static final long MIN = 1_000_000_000_000L;
    private static final long MAX = 9_999_999_999_999L;

    @Override
    public Long approvePayment(PgProvider pgProvider, int amount){
        return ThreadLocalRandom.current().nextLong(MIN, MAX);
    }
}
