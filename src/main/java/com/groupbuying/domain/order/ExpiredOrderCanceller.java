package com.groupbuying.domain.order;

import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.payment.PaymentRepository;
import com.groupbuying.domain.payment.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ExpiredOrderCanceller {
    private final OrderRepository orderRepository;
    private final GroupBuyingRepository groupBuyingRepository;
    private final PaymentRepository paymentRepository;

    @Transactional
    public boolean cancelIfExpired(Long oid, LocalDateTime now) {
        Optional<Order> found = orderRepository.findByOidOnPessimisticLock(oid);
        if (found.isEmpty()) {
            return false;
        }   // 조기 종료
        Order order = found.get();

        if (order.getOrderStatus() != OrderStatus.ORDER_CREATED || now.isBefore(order.getExpiresAt())) {
            return false;
        }

        if (paymentRepository.existsByOrderOidAndStatus(order.getOid(), PaymentStatus.PENDING)) {
            return false;
        }

        order.cancelOrder(now);
        int updateRows = groupBuyingRepository.releaseStockIfPossible(order.getGroupBuying().getGid(), order.getQty());

        if (updateRows == 0) {
            log.error("재고 수정 불가: gid: {}, qty: {}", order.getGroupBuying().getGid(), order.getQty());
            throw new IllegalStateException();
        }
        return true;
    }

    @Transactional
    public int cancelBatchIfExpired(List<Long> oids, LocalDateTime now) {
        int cnt = 0;
        List<Order> orders = orderRepository.findAllByOids(oids);
        Set<Long> pendingOids = new HashSet<>(paymentRepository.findAllOrderOidWithStatusInPending(oids));
        Map<Long, Integer> sumQtyByGid = new HashMap<>();

        for (Order order : orders) {
            if (order.getOrderStatus() != OrderStatus.ORDER_CREATED || now.isBefore(order.getExpiresAt())
                    || pendingOids.contains(order.getOid())) {
                continue;
            }
            order.cancelOrder(now);
            cnt++;
            Long gid = order.getGroupBuying().getGid();
            sumQtyByGid.put(gid, sumQtyByGid.getOrDefault(gid, 0) + order.getQty());
        }
        for (Long gid: sumQtyByGid.keySet().stream().sorted().toList()) {
            // gid를 정렬해서 잠금 순서를 고정
            int updateRows = groupBuyingRepository.releaseStockIfPossible(gid, sumQtyByGid.get(gid));
            if(updateRows == 0) {
                log.error("공동구매 재고 복구 시도 실패: gid = {}, qty =  {}", gid, sumQtyByGid.get(gid));
                throw new IllegalStateException();
            }
        }
        return cnt;
    }
}
