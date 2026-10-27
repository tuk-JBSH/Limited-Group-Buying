package com.groupbuying.domain.product.dto;

/*
    API 명세 §3.1 [POST] 상품 등록 (F-PROD-01)

    POST /api/v1/products, 설명: 판매자가 신규 상품을 등록하고 본인의 취급 상품 목록(PRODUCT_SELLER)에 등록합니다.
    요청: { "name", "category": "ALBUM", "basePrice": 150000, "description" }
    응답 201 Created: data: { "pid": 10, "name", "category", "basePrice", "description" }
    권한: SELLER 역할만 호출할 수 있다.
    검증: name 필수·최대 100자, category 필수(ALBUM/GOODS), basePrice 필수·1 이상(정수), description 선택·최대 1000자.
    처리: 상품을 저장하고 요청한 판매자와의 취급 관계(PRODUCT_SELLER)를 함께 저장한다(같은 트랜잭션).
    실패: 400 INVALID_INPUT, 401 UNAUTHORIZED, 403 FORBIDDEN_ACCESS(SELLER가 아닌 사용자)
 */

import com.groupbuying.domain.product.ProductCategory;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

@Builder
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Getter
public class ProductCreateRequest {
    @NotBlank @Size(min = 1, max = 100)
    private String name;
    @NotNull
    private ProductCategory category;
    @NotNull @Min(1)
    private Integer basePrice;
    @Size(max = 1000)
    private String description;



}
