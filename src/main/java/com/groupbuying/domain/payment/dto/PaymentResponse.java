package com.groupbuying.domain.payment.dto;


import com.groupbuying.domain.payment.Payment;
import com.groupbuying.domain.payment.PaymentStatus;
import com.groupbuying.domain.payment.PgProvider;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
public class PaymentResponse {
    private final Long paymentId;
    private final Long oid;
    private final int amount;
    private final PaymentStatus status;
    private final PgProvider pgProvider;
    private final Long txid;
    private final LocalDateTime requestedAt;
    private final LocalDateTime approvedAt;

    private PaymentResponse(Long paymentId, Long oid, int amount, PaymentStatus status,
                           PgProvider pgProvider, Long txid, LocalDateTime requestedAt,
                           LocalDateTime approvedAt) {
        this.paymentId = paymentId;
        this.oid = oid;
        this.amount = amount;
        this.status = status;
        this.pgProvider = pgProvider;
        this.txid = txid;
        this.requestedAt = requestedAt;
        this.approvedAt = approvedAt;
    }

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getPaymentId(), payment.getOrder().getOid(), payment.getAmount(),
                payment.getStatus(), payment.getPgProvider(), payment.getTxid(),
                payment.getRequestedAt(), payment.getApprovedAt());
    }
}
