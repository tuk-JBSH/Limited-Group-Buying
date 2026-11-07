package com.groupbuying.domain.payment;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.domain.payment.dto.PaymentRequest;
import com.groupbuying.domain.payment.dto.PaymentResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService paymentService;

    @PostMapping("/api/v1/payments/request")
    public ResponseEntity<ApiResponse<PaymentResponse>> requestPayment(@AuthenticationPrincipal Long uid,
                                                                @Valid @RequestBody
                                                                PaymentRequest paymentRequest) {
        PaymentResult res = paymentService.requestPayment(uid, paymentRequest);
        HttpStatus status = res.isCreated() ? HttpStatus.CREATED : HttpStatus.OK;

        return ResponseEntity.status(status)
                .body(ApiResponse.ok(res.getPaymentResponse()));
    }
}
