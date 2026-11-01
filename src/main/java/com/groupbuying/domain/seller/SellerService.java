package com.groupbuying.domain.seller;

import com.groupbuying.common.exception.AlreadySellerException;
import com.groupbuying.common.exception.DuplicateBusinessNumException;
import com.groupbuying.common.exception.UnauthorizedException;
import com.groupbuying.domain.seller.dto.SellerRegisterRequest;
import com.groupbuying.domain.seller.dto.SellerResponse;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/*
    uid로 사용자를 조회함(없으면 UnauthorizedException, 배송지 서비스와 같은 방식).
    이 사용자가 이미 판매자면 AlreadySellerException.
    사업자번호가 이미 있으면 DuplicateBusinessNumException.
    Seller를 저장함.
    사용자의 역할을 SELLER로 바꿈(User.becomeSeller()).
    SellerResponse로 변환해 반환함.
*/

@Service
@RequiredArgsConstructor
public class SellerService {
    private final SellerRepository sellerRepository;
    private final UserRepository userRepository;

    // uid로 유저 확인 -> 판매자가 아닐 경우, 사업자 등록 번호가 중복되지 않을 경우 Seller로 변경
    @Transactional
    public SellerResponse registerSeller(Long uid, SellerRegisterRequest sellerRegisterRequest) {
        User user = userRepository.findById(uid).orElseThrow(UnauthorizedException::new);
        if(sellerRepository.existsByUserUid(uid)) {
            throw new AlreadySellerException();
        }
        if(sellerRepository.existsByBusinessNum(sellerRegisterRequest.getBusinessNum())) {
            throw new DuplicateBusinessNumException();
        }
        String businessNum = sellerRegisterRequest.getBusinessNum();
        String storeName = sellerRegisterRequest.getStoreName();
        Seller seller = Seller.builder().businessNum(businessNum)
                .storeName(storeName).user(user).build();
        Seller saved;
        try{
            saved = sellerRepository.save(seller);
        }catch(DataIntegrityViolationException e){
            throw new DuplicateBusinessNumException();
            // TODO: 로그로 메세지명 남기기 또는 비관적 락으로 수정
        }
        user.becomeSeller();

        return SellerResponse.from(saved);
    }
}