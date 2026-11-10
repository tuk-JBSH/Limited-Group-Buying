package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.exception.PgServiceUnavailableException;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.payment.dto.PaymentRequest;
import com.groupbuying.domain.payment.dto.PaymentResponse;
import com.groupbuying.domain.payment.gateway.PaymentGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {
    private final PaymentGateway paymentGateway;
    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final GroupBuyingRepository groupBuyingRepository;


    @Transactional(noRollbackFor = PgServiceUnavailableException.class)
    public PaymentResult requestPayment(Long uid, PaymentRequest request){
        LocalDateTime now = LocalDateTime.now();

        Order order = orderRepository.findByOidOnPessimisticLock(request.getOid()).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if(!uid.equals(order.getUser().getUid())) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ACCESS);
        }

        Optional<Payment> payment = paymentRepository.findByOrderOidAndStatus(order.getOid(), PaymentStatus.SUCCESS);
        if(payment.isPresent()) {
            return PaymentResult.existing(PaymentResponse.from(payment.get()));
        }

        if(order.getOrderStatus() != OrderStatus.ORDER_CREATED){
            throw new BusinessException(ErrorCode.ALREADY_PROCESSED_ORDER);
        }
        if(!now.isBefore(order.getExpiresAt())){
            throw new BusinessException(ErrorCode.ORDER_EXPIRED);
        }
        if(!request.getAmount().equals(order.getTotalAmount())){
            throw new BusinessException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }

        Payment created = Payment.builder().order(order).amount(request.getAmount())
                .requestedAt(now).pgProvider(request.getPgProvider()).build();
        Payment p = paymentRepository.save(created);

        try{
            Long txid = paymentGateway.approvePayment(request.getPgProvider(), request.getAmount());
            p.approve(txid, now); order.completePayment();
        }
        catch(PgServiceUnavailableException e){
            log.warn("PG 승인 실패: oid={}, pg={}", order.getOid(), request.getPgProvider());
            p.fail(); order.cancelOrder(now);

            int updateRows = groupBuyingRepository.releaseStockIfPossible(order.getGroupBuying().getGid(), order.getQty());
            if(updateRows == 0){
                log.error("재고 수정 불가: gid = {}, qty = {}", order.getGroupBuying().getGid(), order.getQty());
                throw new IllegalStateException();
            }
            throw e;
        }
        return PaymentResult.created(PaymentResponse.from(p));
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPayment(Long uid, Long paymentId){
        Payment payment = paymentRepository.findWithOrderAndUserByPaymentId(paymentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        if(!uid.equals(payment.getOrder().getUser().getUid())) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ACCESS);
        }

        return PaymentResponse.from(payment);
    }
}