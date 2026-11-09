package com.groupbuying.domain.user;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.user.dto.LoginRequest;
import com.groupbuying.domain.user.dto.LoginResponse;
import com.groupbuying.global.security.JwtProperties;
import com.groupbuying.global.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtTokenProvider jwtTokenProvider;
    @Mock
    private JwtProperties jwtProperties;
    @InjectMocks
    private AuthService authService;

    private LoginRequest request(String email, String password) {
        return LoginRequest.builder().email(email).password(password).build();
    }

    private User userWithUid(Long uid) {
        User user = User.builder().email("a@abc.com").password("hashed").name("홍길동").build();
        ReflectionTestUtils.setField(user, "uid", uid);
        return user;
    }

    @Test
    @DisplayName("이메일과 비밀번호가 맞으면 토큰과 만료 시간을 반환한다")
    void login_success_returnsToken() {
        // given
        given(userRepository.findByEmail("a@abc.com")).willReturn(Optional.of(userWithUid(7L)));
        given(passwordEncoder.matches("password1", "hashed")).willReturn(true);
        given(jwtTokenProvider.createToken(7L, Role.USER)).willReturn("token-value");
        given(jwtProperties.expirationTime()).willReturn(3600L);

        // when
        LoginResponse response = authService.login(request("a@abc.com", "password1"));

        // then
        assertThat(response.getAccessToken()).isEqualTo("token-value");
        assertThat(response.getTokenType()).isEqualTo("Bearer");
        assertThat(response.getExpiresIn()).isEqualTo(3600L);
    }

    @Test
    @DisplayName("없는 이메일이면 INVALID_CREDENTIALS이 발생하고 토큰은 만들지 않는다")
    void login_unknownEmail_throwsException() {
        // given
        given(userRepository.findByEmail("none@abc.com")).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> authService.login(request("none@abc.com", "password1")))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_CREDENTIALS);
        verify(jwtTokenProvider, never()).createToken(any(), any());
    }

    @Test
    @DisplayName("비밀번호가 틀리면 같은 예외가 발생하고 토큰은 만들지 않는다")
    void login_wrongPassword_throwsSameException() {
        // given
        given(userRepository.findByEmail("a@abc.com")).willReturn(Optional.of(userWithUid(7L)));
        given(passwordEncoder.matches("wrong-pass1", "hashed")).willReturn(false);

        // when & then
        assertThatThrownBy(() -> authService.login(request("a@abc.com", "wrong-pass1")))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_CREDENTIALS);
        verify(jwtTokenProvider, never()).createToken(any(), any());
    }

    @Test
    @DisplayName("판매자가 로그인하면 SELLER 역할로 토큰을 만든다")
    void login_seller_createsTokenWithSellerRole() {
        // given
        User seller = userWithUid(8L);
        seller.becomeSeller();
        given(userRepository.findByEmail("a@abc.com")).willReturn(Optional.of(seller));
        given(passwordEncoder.matches("password1", "hashed")).willReturn(true);
        given(jwtTokenProvider.createToken(8L, Role.SELLER)).willReturn("seller-token");
        given(jwtProperties.expirationTime()).willReturn(3600L);

        // when
        LoginResponse response = authService.login(request("a@abc.com", "password1"));

        // then
        assertThat(response.getAccessToken()).isEqualTo("seller-token");
        verify(jwtTokenProvider).createToken(8L, Role.SELLER);
    }
}
