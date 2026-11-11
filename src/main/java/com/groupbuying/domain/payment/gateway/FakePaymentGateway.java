package com.groupbuying.domain.payment.gateway;

import com.groupbuying.common.exception.PgServiceUnavailableException;
import com.groupbuying.domain.payment.PgProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

@Component
public class FakePaymentGateway implements PaymentGateway {
    private static final long MIN = 1_000_000_000_000L;
    private static final long MAX = 9_999_999_999_999L;

    // 실제 PG의 응답 지연을 흉내 내는 설정(밀리초). 부하 측정용이며 기본값 0은 지연 없음이다.
    @Value("${payment.fake.latency-ms:0}")
    private long latencyMs;

    @Override
    public Long approvePayment(PgProvider pgProvider, int amount){
        if (latencyMs > 0) {
            try {
                Thread.sleep(latencyMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new PgServiceUnavailableException();
            }
        }
        return ThreadLocalRandom.current().nextLong(MIN, MAX);
    }
}
