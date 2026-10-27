package com.groupbuying.domain.seller.dto;

/*
    [POST] /api/v1/users/sellers: 판매자 등록
    사업자 번호 : 공백아닌 xxx-yy-zzzzz 형태
    판매처 이름 : 공백아닌 최대 100자 제한
 */

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@Builder
@AllArgsConstructor
public class SellerRegisterRequest {
    @Pattern(regexp = "^\\d{3}-\\d{2}-\\d{5}$") @NotBlank
    private String businessNum;
    @Size(max = 100) @NotBlank
    private String storeName;
}
