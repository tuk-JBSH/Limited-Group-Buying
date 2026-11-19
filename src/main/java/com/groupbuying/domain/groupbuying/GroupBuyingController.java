package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.common.response.CursorResponse;
import com.groupbuying.common.response.PageResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingCreateRequest;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingDetailResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingListItemResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

// 관련 명세 §3.2
// POST /api/v1/groupbuyings, 201 CREATED

// GET /api/v1/groupbuyings, 쿼리: status(UPCOMING|ONGOING|SOLD_OUT|ENDED, 선택, 기본 전체),
// page(0부터, 기본 0), size(기본 20, 최대 100).
// 로그인한 사용자(USER, SELLER) 조회. 정렬 startAt 내림차순.
// GET /api/v1/groupbuyings/feed
// 쿼리: status(UPCOMING|ONGOING|SOLD_OUT|ENDED, 선택, 기본 전체),
// size(기본 20, 최대 100), cursor(선택, 없으면 첫 페이지).
// 로그인한 사용자(USER, SELLER) 조회.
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
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(groupBuyingResponse));
    }

    @GetMapping("/api/v1/groupbuyings")
    public ResponseEntity<ApiResponse<PageResponse<GroupBuyingListItemResponse>>> getGroupBuyingListItem(
            @RequestParam(required = false) GroupBuyingStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ){
        PageResponse<GroupBuyingListItemResponse> groupBuyingListItemResponse =
                groupBuyingService.getGroupBuyings(status, page, size);

        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(groupBuyingListItemResponse));
    }

    @GetMapping("/api/v1/groupbuyings/{gid}")
    public ResponseEntity<ApiResponse<GroupBuyingDetailResponse>> getGroupBuying(
            @PathVariable Long gid
    ){
        GroupBuyingDetailResponse groupBuyingDetailResponse = groupBuyingService.getGroupBuying(gid);
        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(groupBuyingDetailResponse));
    }

    @GetMapping("/api/v1/groupbuyings/feed")
    public ResponseEntity<ApiResponse<CursorResponse<GroupBuyingListItemResponse>>> getGroupBuyingListFeed(
            @RequestParam(required = false) GroupBuyingStatus status,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int size
    ){
        CursorResponse<GroupBuyingListItemResponse> groupBuyingListItemCursorResponse =
                groupBuyingService.getGroupBuyingFeed(status, cursor, size);

        return ResponseEntity.status(HttpStatus.OK).body(ApiResponse.ok(groupBuyingListItemCursorResponse));
    }
}