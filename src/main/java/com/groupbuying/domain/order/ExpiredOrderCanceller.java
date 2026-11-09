package com.groupbuying.domain.order;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ExpiredOrderCanceller {
    private final OrderRepository orderRepository;
    private final GroupBuyingRepository groupBuyingRepository;

    @Transactional
    public boolean cancelIfExpired(Long oid, LocalDateTime now) {
        Optional<Order> found = orderRepository.findByOidOnPessimisticLock(oid);
        if (found.isEmpty()) { return false; }   // 조기 종료
        Order order = found.get();

        if(order.getOrderStatus() != OrderStatus.ORDER_CREATED || now.isBefore(order.getExpiresAt())){
            return false;
        }

        order.cancelOrder(now);
        GroupBuying gb = groupBuyingRepository.findByIdOnPessimisticLock(order.getGroupBuying().getGid())
                .orElseThrow(()->new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        gb.releaseStock(order.getQty());
        return true;
    }
}
