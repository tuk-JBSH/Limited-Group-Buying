package com.groupbuying.domain.address;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.domain.address.dto.AddressRegisterRequest;
import com.groupbuying.domain.address.dto.AddressResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

//§2.4 [POST] 배송지 등록
//
//POST /api/v1/users/addresses
//요청: { "address": "서울특별시 강남구 테헤란로 123 4층" }
//응답 201 Created: data: { "addressNum": 101, "address": "서울특별시 강남구 테헤란로 123 4층" }
//검증: address 필수(공백 불가), 최대 255자
//실패: 400 INVALID_INPUT, 401 UNAUTHORIZED
//
//§2.5 [GET] 내 배송지 목록 조회
//
//GET /api/v1/users/addresses
//설명: 인증 토큰의 사용자가 등록한 배송지 목록을 조회합니다.
//응답 200 OK: data: 배열(없으면 []), 정렬은 addressNum 오름차순
//실패: 401 UNAUTHORIZED

@RestController
@RequiredArgsConstructor
public class AddressController {
    private final AddressService addressService;

    @PostMapping("/api/v1/users/addresses")
    public ResponseEntity<ApiResponse<AddressResponse>> registerAddress(
            @AuthenticationPrincipal Long uid,
            @Valid @RequestBody AddressRegisterRequest addressRegisterRequest
    ) {
        AddressResponse addressResponse = addressService.registerAddress(uid, addressRegisterRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(addressResponse));
    }

    @GetMapping("/api/v1/users/addresses")
    public ResponseEntity<ApiResponse<List<AddressResponse>>> getAddresses(
            @AuthenticationPrincipal Long uid
    ) {
        List<AddressResponse> addressResponseList = addressService.getAddresses(uid);
        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(addressResponseList));
    }

    @DeleteMapping("/api/v1/users/addresses/{addressNum}")
    public ResponseEntity<ApiResponse<AddressResponse>> deleteAddress(
            @AuthenticationPrincipal Long uid,
            @PathVariable Long addressNum){
        return ResponseEntity.status(HttpStatus.OK)
                .body(ApiResponse.ok(addressService.deleteAddress(uid, addressNum)));
    }
}