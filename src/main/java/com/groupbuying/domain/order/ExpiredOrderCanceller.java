package com.groupbuying.domain.order;

import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.payment.PaymentRepository;
import com.groupbuying.domain.payment.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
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
        if (found.isEmpty()) { return false; }   // 조기 종료
        Order order = found.get();

        if(order.getOrderStatus() != OrderStatus.ORDER_CREATED || now.isBefore(order.getExpiresAt())){
            return false;
        }

        if(paymentRepository.existsByOrderOidAndStatus(order.getOid(), PaymentStatus.PENDING)){
            return false;
        }

        order.cancelOrder(now);
        int updateRows = groupBuyingRepository.releaseStockIfPossible(order.getGroupBuying().getGid(), order.getQty());

        if(updateRows == 0){
            log.error("재고 수정 불가: gid: {}, qty: {}", order.getGroupBuying().getGid(), order.getQty());
            throw new IllegalStateException();
        }
        return true;
    }
}
