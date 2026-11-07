package com.groupbuying.domain.payment;

import com.groupbuying.domain.payment.dto.PaymentResponse;
import lombok.Getter;

@Getter
public class PaymentResult{
    private final PaymentResponse paymentResponse;
    private final boolean created;

    private PaymentResult(PaymentResponse paymentResponse, boolean created) {
        this.paymentResponse = paymentResponse;
        this.created = created;
    }

    public static PaymentResult existing(PaymentResponse paymentResponse) {
        return new PaymentResult(paymentResponse, false);
    }

    public static PaymentResult created(PaymentResponse paymentResponse) {
        return new PaymentResult(paymentResponse, true);
    }
}