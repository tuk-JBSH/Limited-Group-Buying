package com.groupbuying.domain.order;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

// 스케줄러 연결 검증: 설정으로 켰을 때 스케줄링이 실제로 동작해 서비스를 호출한다.
@SpringBootTest(properties = {"order.expiration.enabled=true", "order.expiration.interval-ms=100"})
class OrderExpirationSchedulerTest {

    @MockitoBean
    private OrderService orderService;
    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("enabled=true면 스케줄러 빈이 만들어지고, 설정한 간격으로 cancelExpiredOrders(now)를 호출한다")
    void enabled_invokesServiceRepeatedly() {
        assertThat(context.getBeanNamesForType(OrderExpirationScheduler.class)).hasSize(1);

        LocalDateTime before = LocalDateTime.now();
        verify(orderService, timeout(5000).atLeast(2)).cancelExpiredOrders(any(LocalDateTime.class));
        assertThat(before).isBeforeOrEqualTo(LocalDateTime.now());
        verify(orderService, atLeastOnce()).cancelExpiredOrders(org.mockito.ArgumentMatchers.argThat(now -> !now.isBefore(before)));
    }
}
