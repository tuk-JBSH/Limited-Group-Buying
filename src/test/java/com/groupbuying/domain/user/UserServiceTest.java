package com.groupbuying.domain.user;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.user.dto.SignupRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {
    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @InjectMocks
    private UserService userService;



    @Test
    @DisplayName("회원 가입을 하면 중복 이메일을 체크하고 중복일시 예외를 생성한다.")
    void signup_duplicateEmail_throwsException(){
        SignupRequest signupRequest = SignupRequest.builder()
                .email("example@example.com").password("abc12345").name("홍길동").build();
        // given: 이메일이 중복되었다는 상황.
        given(userRepository.existsByEmail("example@example.com")).willReturn(true);
        // when: signup 호출
        assertThatThrownBy(()->userService.signup(signupRequest))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.DUPLICATE_EMAIL) // then: 예외 호출
                .hasMessage(ErrorCode.DUPLICATE_EMAIL.getMessage());

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("비밀번호는 암호화되어 저장한다.")
    void signup_savesEncodedPassword(){
        // given: abc12345를 암호화하여 h4shedPw로 설정
        SignupRequest req;
        req = SignupRequest.builder().email("example@example.com")
                .password("abc12345").name("홍길동").build();
        given(passwordEncoder.encode("abc12345"))
                .willReturn("h4shedPW");
        given(userRepository.save(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));

        // when: signup 호출
        userService.signup(req);
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);

        // then: 해쉬된 비밀번호로 설정
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getPassword()).isEqualTo("h4shedPW");
        assertThat(captor.getValue().getPassword()).isNotEqualTo("abc12345");
    }
}