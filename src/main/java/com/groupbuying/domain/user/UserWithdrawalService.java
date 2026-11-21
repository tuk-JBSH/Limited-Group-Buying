package com.groupbuying.domain.user;


import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.address.AddressRepository;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.user.dto.WithdrawResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static com.groupbuying.domain.order.OrderStatus.ORDER_CREATED;
import static com.groupbuying.domain.order.OrderStatus.PAYMENT_COMPLETED;

@Service
@RequiredArgsConstructor
public class UserWithdrawalService {
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final GroupBuyingRepository groupBuyingRepository;
    private final AddressRepository addressRepository;
    private final PasswordEncoder passwordEncoder;

    // DTO 반환
    @Transactional
    public WithdrawResponse withdraw(Long uid) {
        LocalDateTime now = LocalDateTime.now();
        User user = userRepository.findByUidOnPessimisticLock(uid)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));

        // 탈퇴 계정이 메서드 도달 시 인증 실패(401)로 응답(엔티티 예외는 500이 되므로 먼저 번역)
        if(user.isWithdrawn()){
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        boolean isExist = orderRepository.existsByUserUidAndOrderStatusIn(uid,
                List.of(ORDER_CREATED, PAYMENT_COMPLETED));
        if(isExist) {
            throw new BusinessException(ErrorCode.HAS_ACTIVE_ORDER);
        }

        isExist = groupBuyingRepository.existsBySellerUserUidAndEndAtAfter(uid, now);
        if(isExist) {
            throw new BusinessException(ErrorCode.HAS_ACTIVE_GROUPBUYING);
        }

        addressRepository.deleteAllByUid(uid);

        user.withdraw(now, passwordEncoder.encode(UUID.randomUUID().toString()));


        return WithdrawResponse.from(user);
    }
}
