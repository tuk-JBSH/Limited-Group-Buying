package com.groupbuying.domain.order.dto;

/*
    명세 (§4.1 요청·응답과 서비스 확인 순서 ②)

    요청 본문: gid, qty, deliveryAddress
    응답(201 또는 200): oid, gid, deliveryAddress, qty, unitPrice, totalAmount,
    orderStatus, createdAt, expiresAt (uid는 싣지 않음)
    검증 규칙(가정값): gid 필수·1 이상, qty 필수·1 이상, deliveryAddress 필수·255자 이하
    ② 같은 사용자의 같은 공동구매에 진행 중(ORDER_CREATED 또는 PAYMENT_COMPLETED)인 주문이 있으면 기존 주문을 그대로 반환
 */

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

@Builder
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class OrderCreateRequest {
    @NotNull @Min(1)
    private Long gid;
    @NotNull @Min(1)
    private Integer qty;
    @NotBlank @Size(max = 255)
    private String deliveryAddress;
}
