package com.groupbuying.domain.payment;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.exception.PgServiceUnavailableException;
import com.groupbuying.domain.payment.dto.PaymentRequest;
import com.groupbuying.domain.payment.dto.PaymentResponse;
import com.groupbuying.domain.payment.gateway.PaymentGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {
    private final PaymentGateway paymentGateway;
    private final PaymentRepository paymentRepository;
    private final PaymentTransactionService paymentTransactionService;

    public PaymentResult requestPayment(Long uid, PaymentRequest request){
        PaymentStart begin = paymentTransactionService.begin(uid, request);
        if(!begin.isCreated()) {
            return PaymentResult.existing(begin.getPaymentResponse());
        }
        PaymentResponse complete;
        try{
            Long txid = paymentGateway.approvePayment(request.getPgProvider(), request.getAmount());
            complete = paymentTransactionService.complete(begin.getOid(), begin.getPaymentId(), txid);
        }
        catch(PgServiceUnavailableException e){
            log.warn("PG 승인 실패: oid={}, pg={}", begin.getOid(), request.getPgProvider());
            paymentTransactionService.fail(begin.getOid(), begin.getPaymentId());
            throw e;
        }
        return PaymentResult.created(complete);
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