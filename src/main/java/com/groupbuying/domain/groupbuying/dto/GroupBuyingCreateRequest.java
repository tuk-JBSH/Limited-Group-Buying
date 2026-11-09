package com.groupbuying.domain.groupbuying.dto;

/*
    §3.2 요청: pid, round, qtyLimited, priceGroupbuying, startAt, endAt (discountRate는 받지 않음).
*/


import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupBuyingCreateRequest {
    @NotNull @Min(1)
    private Long pid;
    @NotNull @Min(1) @Max(99)
    private Integer round;
    @NotNull @Min(1) @Max(99_999)
    private Integer qtyLimited;
    @NotNull @Min(1) @Max(9_999_999)
    private Integer priceGroupbuying;

    @NotNull
    private LocalDateTime startAt;
    @NotNull @Future
    private LocalDateTime endAt;



}
