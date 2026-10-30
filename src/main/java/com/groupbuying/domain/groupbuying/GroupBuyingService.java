package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.DuplicateRoundException;
import com.groupbuying.common.exception.ForbiddenException;
import com.groupbuying.common.exception.InvalidInputException;
import com.groupbuying.common.exception.ResourceNotFoundException;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingCreateRequest;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingDetailResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingResponse;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.product.ProductSellerRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/*
    POST /api/v1/groupbuyings, SELLER만 호출.
    요청 pid, round, qtyLimited, priceGroupbuying, startAt, endAt(discountRate는 받지 않음).
    판매자는 자기가 취급하는 상품만 개설할 수 있음. 검증 실패는 400 INVALID_INPUT,
    없는 pid는 404 RESOURCE_NOT_FOUND, 취급하지 않는 상품은 403 FORBIDDEN_ACCESS,
    같은 (판매자, 상품, 회차) 중복은 409 DUPLICATE_ROUND.
    검증: startAt은 endAt보다 이전, priceGroupbuying은 상품 기본가 이하. 할인율은 서버가 (기본가 - 할인가) / 기본가 × 100을 소수 첫째 자리로 반올림해 계산·저장.
    응답 201: gid, sid, pid, round, qtyLimited, qtySold(0), priceGroupbuying, discountRate, startAt, endAt, status.
 */

@Service
@RequiredArgsConstructor
public class GroupBuyingService {
    private final SellerRepository sellerRepository;
    private final ProductRepository productRepository;
    private final ProductSellerRepository productSellerRepository;
    private final GroupBuyingRepository groupBuyingRepository;

    @Transactional
    public GroupBuyingResponse createGroupBuying(Long uid, GroupBuyingCreateRequest groupBuyingCreateRequest) {
        Seller seller = sellerRepository.findByUserUid(uid).orElseThrow(ForbiddenException::new);
        Long pid = groupBuyingCreateRequest.getPid();
        Long sid = seller.getSid();
        if(!productRepository.existsById(pid)){
            throw new ResourceNotFoundException();
        }
        Product product = productRepository.findById(pid).orElseThrow(ResourceNotFoundException::new);
        if(!productSellerRepository.existsBySellerSidAndProductPid(sid, pid)) {
            throw new ForbiddenException();
        }

        LocalDateTime startAt = groupBuyingCreateRequest.getStartAt();
        LocalDateTime endAt = groupBuyingCreateRequest.getEndAt();

        boolean isStartBeforeEndAt = startAt.isBefore(endAt);
        if(!isStartBeforeEndAt){
            throw new InvalidInputException();
        }

        int basePrice = product.getBasePrice();
        int priceGroupbuying = groupBuyingCreateRequest.getPriceGroupbuying();

        if(priceGroupbuying > basePrice) {
            throw new InvalidInputException();
        }
        int round = groupBuyingCreateRequest.getRound();
        if(groupBuyingRepository.existsBySellerSidAndProductPidAndRound(sid, pid, round)){
            throw new DuplicateRoundException();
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
        GroupBuying groupBuying = groupBuyingRepository.findById(gid).orElseThrow(ResourceNotFoundException::new);

        return GroupBuyingDetailResponse.from(groupBuying, LocalDateTime.now());
    }
}
