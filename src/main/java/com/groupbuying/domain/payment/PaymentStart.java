package com.groupbuying.domain.payment;

import com.groupbuying.domain.payment.dto.PaymentResponse;
import lombok.Getter;

@Getter
public class PaymentStart {
    private final PaymentResponse paymentResponse;
    private final Long paymentId;
    private final Long oid;
    private final boolean created;

    private PaymentStart(PaymentResponse paymentResponse, boolean created) {
        this.paymentResponse = paymentResponse;
        this.paymentId = paymentResponse.getPaymentId();
        this.oid = paymentResponse.getOid();
        this.created = created;
    }

    public static PaymentStart existing(PaymentResponse paymentResponse) {
        return new PaymentStart(paymentResponse, false);
    }

    public static PaymentStart created(PaymentResponse paymentResponse) {
        return new PaymentStart(paymentResponse, true);
    }
}