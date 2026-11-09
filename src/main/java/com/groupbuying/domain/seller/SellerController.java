package com.groupbuying.domain.seller;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.domain.seller.dto.SellerRegisterRequest;
import com.groupbuying.domain.seller.dto.SellerResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// §2.4 [POST] 배송지 등록
// POST /api/v1/users/sellers,
// 파라미터는 @AuthenticationPrincipal Long uid와
// @Valid @RequestBody SellerRegisterRequest, 응답은 201 Created.

@RestController
@RequiredArgsConstructor
public class SellerController {
    private final SellerService sellerService;

    @PostMapping("/api/v1/users/sellers")
    public ResponseEntity<ApiResponse<SellerResponse>> registerSeller(
            @AuthenticationPrincipal Long uid,
            @Valid @RequestBody SellerRegisterRequest sellerRegisterRequest
    ) {
        SellerResponse sellerResponse = sellerService.registerSeller(uid, sellerRegisterRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(sellerResponse));
    }
}