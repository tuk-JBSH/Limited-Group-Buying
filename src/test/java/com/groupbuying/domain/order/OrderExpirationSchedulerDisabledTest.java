package com.groupbuying.domain.order;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

// 테스트 설정(order.expiration.enabled=false)에서는 스케줄러 빈이 만들어지지 않는다.
@SpringBootTest
class OrderExpirationSchedulerDisabledTest {

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("enabled=false면 스케줄러 빈이 만들어지지 않는다")
    void disabled_noSchedulerBean() {
        assertThat(context.getBeanNamesForType(OrderExpirationScheduler.class)).isEmpty();
    }
}
