package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingCreateRequest;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingDetailResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

// 관련 명세 §3.2
// POST /api/v1/groupbuyings, 201 CREATED

@RestController
@RequiredArgsConstructor
public class GroupBuyingController {
    private final GroupBuyingService groupBuyingService;

    @PostMapping("/api/v1/groupbuyings")
    public ResponseEntity<ApiResponse<GroupBuyingResponse>> createGroupBuying(
            @AuthenticationPrincipal Long uid,
            @Valid @RequestBody GroupBuyingCreateRequest groupBuyingCreateRequest
    ) {
        GroupBuyingResponse groupBuyingResponse = groupBuyingService.createGroupBuying(uid, groupBuyingCreateRequest);
        return new ResponseEntity<>(ApiResponse.ok(groupBuyingResponse), HttpStatus.CREATED);
    }

    @GetMapping("/api/v1/groupbuyings/{gid}")
    public ResponseEntity<ApiResponse<GroupBuyingDetailResponse>> getGroupBuying(
            @PathVariable Long gid
    ){
        GroupBuyingDetailResponse groupBuyingDetailResponse = groupBuyingService.getGroupBuying(gid);
        return new ResponseEntity<>(ApiResponse.ok(groupBuyingDetailResponse), HttpStatus.OK);
    }
}