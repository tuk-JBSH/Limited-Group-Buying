package com.groupbuying.domain.seller;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.seller.dto.SellerRegisterRequest;
import com.groupbuying.domain.seller.dto.SellerResponse;
import com.groupbuying.domain.user.Role;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SellerServiceTest {

    @Mock
    private SellerRepository sellerRepository;
    @Mock
    private UserRepository userRepository;
    @InjectMocks
    private SellerService sellerService;

    private User user() {
        return User.builder().email("a@abc.com").password("hashed").name("홍길동").build();
    }

    private SellerRegisterRequest request() {
        return SellerRegisterRequest.builder().businessNum("123-45-67890").storeName("테크스토어").build();
    }

    @Test
    @DisplayName("등록하면 판매자를 저장하고, 사용자의 역할을 SELLER로 바꾸고, sid·사업자번호·상호명을 응답한다")
    void registerSeller_success() {
        // given
        User user = user();
        given(userRepository.findById(1L)).willReturn(Optional.of(user));
        given(sellerRepository.existsByBusinessNum("123-45-67890")).willReturn(false);
        given(sellerRepository.save(any(Seller.class))).willAnswer(invocation -> {
            Seller saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "sid", 5L);
            return saved;
        });

        // when
        SellerResponse response = sellerService.registerSeller(1L, request());

        // then
        ArgumentCaptor<Seller> captor = ArgumentCaptor.forClass(Seller.class);
        verify(sellerRepository).save(captor.capture());
        assertThat(captor.getValue().getBusinessNum()).isEqualTo("123-45-67890");
        assertThat(captor.getValue().getStoreName()).isEqualTo("테크스토어");
        assertThat(ReflectionTestUtils.getField(captor.getValue(), "user")).isSameAs(user);
        assertThat(user.getRole()).isEqualTo(Role.SELLER);
        assertThat(response.getSid()).isEqualTo(5L);
        assertThat(response.getBusinessNum()).isEqualTo("123-45-67890");
        assertThat(response.getStoreName()).isEqualTo("테크스토어");
    }

    @Test
    @DisplayName("존재하지 않는 사용자의 uid면 UNAUTHORIZED")
    void registerSeller_unknownUser_throwsUnauthorized() {
        given(userRepository.findById(9L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> sellerService.registerSeller(9L, request()))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.UNAUTHORIZED);
        verify(sellerRepository, never()).save(any());
    }

    @Test
    @DisplayName("이미 판매자인 사용자는 ALREADY_SELLER이고 저장하지 않는다")
    void registerSeller_alreadySeller_throwsException() {
        User user = user();
        given(userRepository.findById(1L)).willReturn(Optional.of(user));
        given(sellerRepository.existsByUserUid(1L)).willReturn(true);

        assertThatThrownBy(() -> sellerService.registerSeller(1L, request()))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.ALREADY_SELLER);
        verify(sellerRepository, never()).save(any());
    }

    @Test
    @DisplayName("이미 등록된 사업자번호면 DUPLICATE_BUSINESS_NUM이고 역할을 바꾸지 않는다")
    void registerSeller_duplicateBusinessNum_throwsException() {
        User user = user();
        given(userRepository.findById(1L)).willReturn(Optional.of(user));
        given(sellerRepository.existsByBusinessNum("123-45-67890")).willReturn(true);

        assertThatThrownBy(() -> sellerService.registerSeller(1L, request()))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.DUPLICATE_BUSINESS_NUM);
        verify(sellerRepository, never()).save(any());
        assertThat(user.getRole()).isEqualTo(Role.USER);
    }

    @Test
    @DisplayName("동시 요청으로 DB 유일 제약에 걸리면 DUPLICATE_BUSINESS_NUM이고 역할을 바꾸지 않는다")
    void registerSeller_uniqueConstraintViolation_throwsDuplicate() {
        User user = user();
        given(userRepository.findById(1L)).willReturn(Optional.of(user));
        given(sellerRepository.existsByBusinessNum("123-45-67890")).willReturn(false);
        given(sellerRepository.save(any(Seller.class))).willThrow(new DataIntegrityViolationException("unique"));

        assertThatThrownBy(() -> sellerService.registerSeller(1L, request()))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.DUPLICATE_BUSINESS_NUM);
        assertThat(user.getRole()).isEqualTo(Role.USER);
    }
}
