package com.groupbuying.domain.address;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.address.dto.AddressRegisterRequest;
import com.groupbuying.domain.address.dto.AddressResponse;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AddressServiceTest {

    @Mock
    private AddressRepository addressRepository;
    @Mock
    private UserRepository userRepository;
    @InjectMocks
    private AddressService addressService;

    private User user() {
        return User.builder().email("a@abc.com").password("hashed").name("홍길동").build();
    }

    private Address address(Long addressNum, User owner, String text) {
        Address address = Address.builder().address(text).user(owner).build();
        ReflectionTestUtils.setField(address, "addressNum", addressNum);
        return address;
    }

    private AddressRegisterRequest request(String text) {
        return AddressRegisterRequest.builder().address(text).build();
    }

    @Test
    @DisplayName("등록하면 토큰의 사용자를 소유자로 저장하고, addressNum과 address를 응답한다")
    void registerAddress_savesWithOwner_andReturnsResponse() {
        // given
        User owner = user();
        given(userRepository.findById(1L)).willReturn(Optional.of(owner));
        given(addressRepository.save(any(Address.class)))
                .willAnswer(invocation -> {
                    Address saved = invocation.getArgument(0);
                    ReflectionTestUtils.setField(saved, "addressNum", 101L);
                    return saved;
                });

        // when
        AddressResponse response = addressService.registerAddress(1L, request("서울특별시 강남구 테헤란로 123 4층"));

        // then
        ArgumentCaptor<Address> captor = ArgumentCaptor.forClass(Address.class);
        verify(addressRepository).save(captor.capture());
        assertThat(captor.getValue().getAddress()).isEqualTo("서울특별시 강남구 테헤란로 123 4층");
        assertThat(ReflectionTestUtils.getField(captor.getValue(), "user")).isSameAs(owner);
        assertThat(response.getAddressNum()).isEqualTo(101L);
        assertThat(response.getAddress()).isEqualTo("서울특별시 강남구 테헤란로 123 4층");
    }

    @Test
    @DisplayName("토큰의 사용자가 존재하지 않으면 UNAUTHORIZED이 발생하고 저장하지 않는다")
    void registerAddress_unknownUser_throwsUnauthorized() {
        // given
        given(userRepository.findById(999L)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> addressService.registerAddress(999L, request("주소")))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.UNAUTHORIZED);
        verify(addressRepository, never()).save(any());
    }

    @Test
    @DisplayName("목록은 저장소가 돌려준 순서대로 변환해서 반환한다")
    void getAddresses_returnsMappedListInRepositoryOrder() {
        // given
        User owner = user();
        given(addressRepository.findAllByUserUidOrderByAddressNumAsc(1L))
                .willReturn(List.of(address(1L, owner, "첫 번째 주소"), address(2L, owner, "두 번째 주소")));

        // when
        List<AddressResponse> responses = addressService.getAddresses(1L);

        // then
        assertThat(responses).extracting(AddressResponse::getAddressNum).containsExactly(1L, 2L);
        assertThat(responses).extracting(AddressResponse::getAddress).containsExactly("첫 번째 주소", "두 번째 주소");
    }

    @Test
    @DisplayName("등록한 배송지가 없으면 null이 아니라 빈 목록을 반환한다")
    void getAddresses_noAddresses_returnsEmptyList() {
        // given
        given(addressRepository.findAllByUserUidOrderByAddressNumAsc(1L)).willReturn(List.of());

        // when & then
        assertThat(addressService.getAddresses(1L)).isNotNull().isEmpty();
    }
}
