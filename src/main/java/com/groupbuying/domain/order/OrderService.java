package com.groupbuying.domain.order;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.response.PageResponse;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.groupbuying.GroupBuyingStatus;
import com.groupbuying.domain.order.dto.*;
import com.groupbuying.domain.payment.PaymentRepository;
import com.groupbuying.domain.payment.PaymentStatus;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
@Service
@Slf4j
public class OrderService {
    private final OrderRepository orderRepository;
    private final GroupBuyingRepository groupBuyingRepository;
    private final UserRepository userRepository;
    private final ExpiredOrderCanceller expiredOrderCanceller;
    private final PaymentRepository paymentRepository;

    private static final List<OrderStatus> ACTIVE_STATUSES =
            List.of(OrderStatus.ORDER_CREATED, OrderStatus.PAYMENT_COMPLETED);
    private static final int MAX_PER_QUANTITY = 1;
    private static final int BATCH_SIZE = 100;

    @Transactional
    public OrderResult createOrder(Long uid, OrderCreateRequest orderCreateRequest) {
        LocalDateTime now = LocalDateTime.now();
        User user = userRepository.findByUidOnPessimisticLock(uid).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        // 탈퇴한 계정은 주문할 수 없다(인증 실패 401). 사용자 행 잠금을 잡은 뒤에 확인해야 탈퇴와 주문이 동시에 와도 한쪽만 성공한다.
        if (user.isWithdrawn()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        Long gid = orderCreateRequest.getGid();
        GroupBuying groupBuying = groupBuyingRepository.findById(gid)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Optional<Order> active = orderRepository.findActiveOrder(uid, gid, ACTIVE_STATUSES);

        if (active.isPresent()) {
            return OrderResult.existing(OrderResponse.from(active.get()));
        }

        GroupBuyingStatus status = groupBuying.checkValidGroupBuyingStatus(now);
        if (status == GroupBuyingStatus.UPCOMING || status == GroupBuyingStatus.ENDED) {
            throw new BusinessException(ErrorCode.INVALID_PERIOD);
        }
        int qty = orderCreateRequest.getQty();
        if (qty > MAX_PER_QUANTITY) {
            log.warn("Warning: 수량이 {}을 초과할 수 없습니다.\nuid: {}, gid:{}, qty:{}", MAX_PER_QUANTITY, uid, gid, qty);
            throw new BusinessException(ErrorCode.EXCEEDED_MAX_QUANTITY);
        }
        int updatedRows = groupBuyingRepository.reserveStockIfAvailable(gid, qty);
        if(updatedRows == 0){
            throw new BusinessException(ErrorCode.OUT_OF_STOCK);
        }
        Order order = Order.builder().groupBuying(groupBuying).user(user)
                .deliveryAddress(orderCreateRequest.getDeliveryAddress()).qty(qty)
                .unitPrice(groupBuying.getPriceGroupbuying()).totalAmount(groupBuying.getPriceGroupbuying() * qty)
                .createdAt(now).build();

        Order saved = orderRepository.save(order);
        OrderResponse orderResponse = OrderResponse.from(saved);
        return OrderResult.created(orderResponse);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderListItemResponse> getMyOrders(Long uid, int page, int size) {
        if (!(page >= 0 && size >= 1 && size <= 100)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        Pageable pageable = PageRequest.of(page, size, Sort.Direction.DESC, "createdAt");
        Page<Order> orderPages = orderRepository.findMyOrders(uid, pageable);

        List<OrderListItemResponse> orderList = orderPages.getContent().stream().map(OrderListItemResponse::from).toList();

        return PageResponse.from(orderPages, orderList);
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse getOrder(Long uid, Long oid) {
        Order order = orderRepository.findDetailById(oid).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (!order.getUser().getUid().equals(uid)) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ACCESS);
        } else return OrderDetailResponse.from(order);
    }

    @Transactional
    public OrderCancelResponse cancelOrder(Long uid, Long oid) {
        Order order = orderRepository.findByOidOnPessimisticLock(oid)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (!order.getUser().getUid().equals(uid)) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ACCESS);
        }
        boolean isPendingExist = paymentRepository
                .existsByOrderOidAndStatus(order.getOid(), PaymentStatus.PENDING);
        if(isPendingExist){
            throw new BusinessException(ErrorCode.PAYMENT_IN_PROGRESS);
        }

        LocalDateTime now = LocalDateTime.now();
        order.cancelOrder(now);

        int updatedRows = groupBuyingRepository.releaseStockIfPossible(order.getGroupBuying().getGid(),
                order.getQty());
        if(updatedRows == 0){
            log.error("재고 복구 실패: gid={}, qty={}",  order.getGroupBuying().getGid(), order.getQty());
            throw new IllegalStateException();
        }

        return OrderCancelResponse.from(order);
    }

    public int cancelExpiredOrders(LocalDateTime now){
        List<Long> expiredOrdersOid = orderRepository.findOidInExpiredOrders(OrderStatus.ORDER_CREATED, now);
        int cnt = 0;

        // 배치 단위(BATCH_SIZE=100) 취소
        for (int i = 0; i < expiredOrdersOid.size(); i += BATCH_SIZE) {
            List<Long> expiredSubList = expiredOrdersOid.subList(i, Math.min(i+BATCH_SIZE,  expiredOrdersOid.size()));
            try{
                cnt += expiredOrderCanceller.cancelBatchIfExpired(expiredSubList, now);
            } catch (RuntimeException e) {
                for(Long oid: expiredSubList){
                    try {
                        boolean isCancelled = expiredOrderCanceller.cancelIfExpired(oid, now);
                        if (isCancelled) cnt++;
                    }
                    catch (RuntimeException e1) {
                        log.error("만료 주문 취소 실패 : oid = {}", oid, e1);
                    }
                }
                log.warn("만료 주문 배치 재고 취소 실패 : ", e);
            }
        }

        return cnt;
    }
}
