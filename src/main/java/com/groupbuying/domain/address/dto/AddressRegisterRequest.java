package com.groupbuying.domain.address.dto;

/*
### 2.4 [POST] 배송지 등록
API 명세 §2.4 요청: { "address": "서울특별시 강남구 테헤란로 123 4층" }, 검증: address 필수(공백 불가), 최대 255자.
응답: data: { "addressNum": 101, "address": "서울특별시 강남구 테헤란로 123 4층" } (uid 제외)
OpenAPI: AddressRegisterRequest(address 필수, 1~255자), AddressResponse(addressNum, address)
 */

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@Builder
@AllArgsConstructor
public class AddressRegisterRequest {
    @Size(min = 1, max = 255) @NotBlank
    private String address;
}
