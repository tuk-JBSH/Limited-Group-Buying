package com.groupbuying.domain.order;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.domain.order.dto.OrderCreateRequest;
import com.groupbuying.domain.order.dto.OrderResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;

    @PostMapping("/api/v1/orders")
    public ResponseEntity<ApiResponse<OrderResponse>> createOrder(
            @AuthenticationPrincipal Long uid,
            @Valid @RequestBody OrderCreateRequest req) {
        OrderResult res = orderService.createOrder(uid, req);
        if(res.isCreated()){
            return new ResponseEntity<>(ApiResponse.ok(res.getOrderResponse()), HttpStatus.CREATED);
        }
        else
            return new ResponseEntity<>(ApiResponse.ok(res.getOrderResponse()), HttpStatus.OK);

    }

}
