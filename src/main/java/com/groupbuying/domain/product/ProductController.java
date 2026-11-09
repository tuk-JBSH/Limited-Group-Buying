package com.groupbuying.domain.product;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.domain.product.dto.ProductCreateRequest;
import com.groupbuying.domain.product.dto.ProductResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/*
    API 명세 §3.1 [POST] 상품 등록: POST /api/v1/products,
    요청 { "name", "category", "basePrice", "description" },
    응답 201 Created data: { "pid", "name", "category", "basePrice", "description" },
    권한 SELLER만,
    실패 400 INVALID_INPUT·401 UNAUTHORIZED·403 FORBIDDEN_ACCESS.
 */

@RestController
@RequiredArgsConstructor
public class ProductController {
    private final ProductService productService;

    @PostMapping("/api/v1/products")
    public ResponseEntity<ApiResponse<ProductResponse>> createProduct(
            @AuthenticationPrincipal Long uid,
            @Valid @RequestBody ProductCreateRequest productRegisterRequest
    ) {
        ProductResponse productResponse = productService.createProduct(uid, productRegisterRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(productResponse));
    }
}