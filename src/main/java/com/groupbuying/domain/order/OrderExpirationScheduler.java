package com.groupbuying.domain.order;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "order.expiration.enabled", havingValue = "true",  matchIfMissing = true)
public class OrderExpirationScheduler {
    private final OrderService orderService;

    @Scheduled(fixedDelayString = "${order.expiration.interval-ms}") //
    public void scheduledOrderExpiration() {
        LocalDateTime now = LocalDateTime.now();
        int cnt = orderService.cancelExpiredOrders(now);
        if (cnt > 0) {
            log.info("{} orders have been cancelled", cnt);
        }
    }
}