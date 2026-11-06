package com.groupbuying.domain.payment.dto;


import com.groupbuying.domain.payment.PgProvider;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PROTECTED)
@Builder
public class PaymentRequest {
    @NotNull
    @Min(1)
    private Long oid;

    @NotNull
    @Min(1)
    private Integer amount;

    @NotNull
    private PgProvider pgProvider;
}
