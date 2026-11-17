package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.response.PageResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingCreateRequest;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingDetailResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingListItemResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingResponse;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.product.ProductSellerRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

/*
    POST /api/v1/groupbuyings, SELLER만 호출.
    요청 pid, round, qtyLimited, priceGroupbuying, startAt, endAt(discountRate는 받지 않음).
    판매자는 자기가 취급하는 상품만 개설할 수 있음. 검증 실패는 400 INVALID_INPUT,
    없는 pid는 404 RESOURCE_NOT_FOUND, 취급하지 않는 상품은 403 FORBIDDEN_ACCESS,
    같은 (판매자, 상품, 회차) 중복은 409 DUPLICATE_ROUND.
    검증: startAt은 endAt보다 이전, priceGroupbuying은 상품 기본가 이하. 할인율은 서버가 (기본가 - 할인가) / 기본가 × 100을 소수 첫째 자리로 반올림해 계산·저장.
    응답 201: gid, sid, pid, round, qtyLimited, qtySold(0), priceGroupbuying, discountRate, startAt, endAt, status.

    §3.3
    GET /api/v1/groupbuyings, 쿼리: status(UPCOMING|ONGOING|SOLD_OUT|ENDED, 선택, 기본 전체),
    page(0부터, 기본 0), size(기본 20, 최대 100).
    로그인한 사용자(USER, SELLER) 조회. 정렬 startAt 내림차순.
    응답 200의 data는 PageResponse. 실패 400 INVALID_INPUT(잘못된 status, 음수 page, 범위 밖 size), 401 UNAUTHORIZED.
 */

@Service
@RequiredArgsConstructor
public class GroupBuyingService {
    private final SellerRepository sellerRepository;
    private final ProductRepository productRepository;
    private final ProductSellerRepository productSellerRepository;
    private final GroupBuyingRepository groupBuyingRepository;
    private final GroupBuyingCountCache groupBuyingCountCache;

    @Transactional
    public GroupBuyingResponse createGroupBuying(Long uid, GroupBuyingCreateRequest groupBuyingCreateRequest) {
        Seller seller = sellerRepository.findByUserUid(uid).orElseThrow(() -> new BusinessException(ErrorCode.FORBIDDEN_ACCESS));
        Long pid = groupBuyingCreateRequest.getPid();
        Long sid = seller.getSid();
        if(!productRepository.existsById(pid)){
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        Product product = productRepository.findById(pid).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if(!productSellerRepository.existsBySellerSidAndProductPid(sid, pid)) {
            throw new BusinessException(ErrorCode.FORBIDDEN_ACCESS);
        }

        LocalDateTime startAt = groupBuyingCreateRequest.getStartAt();
        LocalDateTime endAt = groupBuyingCreateRequest.getEndAt();

        boolean isStartBeforeEndAt = startAt.isBefore(endAt);
        if(!isStartBeforeEndAt){
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        int basePrice = product.getBasePrice();
        int priceGroupbuying = groupBuyingCreateRequest.getPriceGroupbuying();

        if(priceGroupbuying > basePrice) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        int round = groupBuyingCreateRequest.getRound();
        if(groupBuyingRepository.existsBySellerSidAndProductPidAndRound(sid, pid, round)){
            throw new BusinessException(ErrorCode.DUPLICATE_ROUND);
        }

        // 명세는 백분율 표기, 위는 소수점 계산. 첫째짜리 반올림

        double discountRate = calcDiscountRate(basePrice, priceGroupbuying);

        GroupBuying saved = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(round).qtyLimited(groupBuyingCreateRequest.getQtyLimited())
                .priceGroupbuying(priceGroupbuying).discountRate(discountRate).startAt(startAt).endAt(endAt).build());

        return GroupBuyingResponse.from(saved, LocalDateTime.now());
    }

    private double calcDiscountRate(int basePrice, int priceGroupbuying) {
        double rawRatio = 100 * (double)(basePrice - priceGroupbuying) / basePrice;
        // %로 변환: xx.xxxx% -> xxx.xxx% -> xxx% -> xx.x%
        return Math.round(10 * rawRatio)/ 10.0;
    }

    @Transactional(readOnly = true)
    public GroupBuyingDetailResponse getGroupBuying(Long gid) {
        GroupBuying groupBuying = groupBuyingRepository.findById(gid).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        return GroupBuyingDetailResponse.from(groupBuying, LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public PageResponse<GroupBuyingListItemResponse> getGroupBuyings(GroupBuyingStatus status, int page, int size) {
        if(!(page >= 0 && size >= 1 && size <= 100)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by("startAt").descending());
        LocalDateTime now = LocalDateTime.now();
        List<Long> ids;
        LongSupplier loader;

        switch (status) {
            case UPCOMING -> {
                ids = groupBuyingRepository.findAllGidWithUpcoming(now, pageable);
                loader = () -> groupBuyingRepository.findAllGidWithUpcomingCount(now);
            }
            case ONGOING -> {
                ids = groupBuyingRepository.findAllGidWithOngoing(now, pageable);
                loader = () -> groupBuyingRepository.findAllGidWithOngoingCount(now);
            }
            case SOLD_OUT -> {
                ids = groupBuyingRepository.findAllGidWithSoldOut(now, pageable);
                loader = () -> groupBuyingRepository.findAllGidWithSoldOutCount(now);
            }
            case ENDED -> {
                pageable = PageRequest.of(page, size,
                        Sort.by(Sort.Order.desc("endAt"), Sort.Order.desc("gid")));
                ids = groupBuyingRepository.findAllGidWithEnded(now, pageable);
                loader = () -> groupBuyingRepository.findAllGidWithEndedCount(now);
            }
            case null -> {
                // null -> All로 판정
                ids = groupBuyingRepository.findAllGid(pageable);
                loader = groupBuyingRepository::findAllGidCount;
            }
            default -> throw new IllegalStateException("Unexpected value: " + status);
        }
        long total = groupBuyingCountCache.count(status, now, loader);
        Page<Long> pages = new PageImpl<>(ids, pageable, total);

        List<GroupBuying> gbs = groupBuyingRepository.findAllWithProductAndSellerByGidIn(pages.getContent());
        for(GroupBuying gb : gbs) {
            if(gb == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        Map<Long, GroupBuying> gbByGid = gbs.stream()
                .collect(Collectors.toMap(GroupBuying::getGid, Function.identity()));

        List<GroupBuyingListItemResponse> list = pages.getContent().stream()
                .map((gid)->GroupBuyingListItemResponse.from(gbByGid.get(gid), now)).toList();

        return PageResponse.from(pages, list);
    }
}
