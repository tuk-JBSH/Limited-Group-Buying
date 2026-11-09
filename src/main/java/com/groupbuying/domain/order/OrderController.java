package com.groupbuying.domain.order;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.common.response.PageResponse;
import com.groupbuying.domain.order.dto.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;

    @PostMapping("/api/v1/orders")
    public ResponseEntity<ApiResponse<OrderResponse>> createOrder(
            @AuthenticationPrincipal Long uid,
            @Valid @RequestBody OrderCreateRequest req) {
        OrderResult res = orderService.createOrder(uid, req);
        HttpStatus status = res.isCreated() ? HttpStatus.CREATED : HttpStatus.OK;

        return ResponseEntity.status(status).body(ApiResponse.ok(res.getOrderResponse()));
    }

    @GetMapping("/api/v1/orders")
    public ResponseEntity<ApiResponse<PageResponse<OrderListItemResponse>>> getMyOrders(
            @AuthenticationPrincipal Long uid,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        PageResponse<OrderListItemResponse> responseList = orderService.getMyOrders(uid, page, size);

        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(responseList));
    }

    @GetMapping("/api/v1/orders/{oid}")
    public ResponseEntity<ApiResponse<OrderDetailResponse>> getOrder(
            @AuthenticationPrincipal Long uid,
            @PathVariable Long oid
    ) {
        OrderDetailResponse res = orderService.getOrder(uid, oid);

        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(res));
    }

    @PostMapping("/api/v1/orders/{oid}/cancel")
    public ResponseEntity<ApiResponse<OrderCancelResponse>> cancelOrder(
            @AuthenticationPrincipal Long uid,
            @PathVariable Long oid
    ){
        OrderCancelResponse res = orderService.cancelOrder(uid, oid);

        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(res));
    }

}
