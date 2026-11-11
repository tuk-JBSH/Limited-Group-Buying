package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.payment.dto.PaymentRequest;
import com.groupbuying.domain.payment.dto.PaymentResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Slf4j
@RequiredArgsConstructor
@Service
public class PaymentTransactionService {
    private final OrderRepository orderRepository;
    private final GroupBuyingRepository groupBuyingRepository;
    private final PaymentRepository paymentRepository;

    @Transactional
    public PaymentStart begin(Long uid, PaymentRequest request){
        Order order = orderRepository.findByOidOnPessimisticLock(request.getOid())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if(!uid.equals(order.getUser().getUid())){
            throw new BusinessException(ErrorCode.FORBIDDEN_ACCESS);
        }
        Optional<Payment> existPayment = paymentRepository.findByOrderOidAndStatus(order.getOid(), PaymentStatus.SUCCESS);
        if(existPayment.isPresent()){
            return PaymentStart.existing(PaymentResponse.from(existPayment.get()));
        }
        if(paymentRepository.existsByOrderOidAndStatus(order.getOid(), PaymentStatus.PENDING)){
            throw new BusinessException(ErrorCode.PAYMENT_IN_PROGRESS);
        }

        if(order.getOrderStatus() != OrderStatus.ORDER_CREATED){
            throw new BusinessException(ErrorCode.ALREADY_PROCESSED_ORDER);
        }
        LocalDateTime now = LocalDateTime.now();
        if(!now.isBefore(order.getExpiresAt())){
            throw new BusinessException(ErrorCode.ORDER_EXPIRED);
        }
        if(!request.getAmount().equals(order.getTotalAmount())){
            throw new BusinessException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }

        Payment created = paymentRepository.save(Payment.builder().order(order).amount(request.getAmount())
                .requestedAt(now).pgProvider(request.getPgProvider()).build());

        return PaymentStart.created(PaymentResponse.from(created));
    }

    @Transactional
    public PaymentResponse complete(Long oid, Long paymentId, Long txid) {
        Order order = orderRepository.findByOidOnPessimisticLock(oid)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        payment.approve(txid, LocalDateTime.now());
        order.completePayment();

        return PaymentResponse.from(payment);
    }

    @Transactional
    public void fail(Long oid, Long paymentId){
        Order order = orderRepository.findByOidOnPessimisticLock(oid)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Optional<Payment> payment = paymentRepository.findById(paymentId);
        if(payment.isEmpty()){
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        payment.ifPresent(Payment::fail);
        order.cancelOrder(LocalDateTime.now());

        int updateRows = groupBuyingRepository
                .releaseStockIfPossible(order.getGroupBuying().getGid(), order.getQty());
        if(updateRows == 0){
            log.error("재고 복구 실패 : oid = {}, qty = {}", order.getOid(), order.getQty());
            throw new IllegalStateException();
        }
    }

}
