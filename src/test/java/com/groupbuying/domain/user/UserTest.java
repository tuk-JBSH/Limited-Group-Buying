package com.groupbuying.domain.user;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.springframework.test.util.ReflectionTestUtils;

class UserTest {

    private User.UserBuilder baseBuilder() {
        return User.builder().email("a@abc.com").password("hashed").name("홍길동");
    }

    @Test
    @DisplayName("역할을 지정하지 않으면 기본 역할은 USER다")
    void builder_withoutRole_defaultsToUser() {
        User user = baseBuilder().build();

        assertThat(user.getRole()).isEqualTo(Role.USER);
    }

    @Test
    @DisplayName("빌더로 지정한 역할은 무시되지 않고 그대로 사용된다")
    void builder_withRole_keepsRole() {
        User seller = baseBuilder().role(Role.SELLER).build();

        assertThat(seller.getRole()).isEqualTo(Role.SELLER);
    }

    @Test
    @DisplayName("becomeSeller를 호출하면 SELLER가 되고, 여러 번 호출해도 SELLER다 (멱등)")
    void becomeSeller_isIdempotent() {
        User user = baseBuilder().build();

        user.becomeSeller();
        user.becomeSeller();

        assertThat(user.getRole()).isEqualTo(Role.SELLER);
    }

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 20, 15, 30, 0);

    private User userWithUid(long uid) {
        User user = baseBuilder().build();
        ReflectionTestUtils.setField(user, "uid", uid);
        return user;
    }

    @Test
    @DisplayName("탈퇴 전에는 탈퇴 상태가 아니고 deletedAt이 비어 있다")
    void newUser_isNotWithdrawn() {
        User user = baseBuilder().build();

        assertThat(user.isWithdrawn()).isFalse();
        assertThat(user.getDeletedAt()).isNull();
    }

    @Test
    @DisplayName("withdraw: 이메일·이름·비밀번호를 익명화하고 탈퇴 시각을 기록한다")
    void withdraw_anonymizesAndRecordsTime() {
        User user = userWithUid(7L);

        user.withdraw(NOW, "unusable-hash");

        assertThat(user.getEmail()).isEqualTo("deleted-7@deleted.invalid");
        assertThat(user.getName()).isEqualTo("탈퇴한 회원");
        assertThat(user.getPassword()).isEqualTo("unusable-hash");
        assertThat(user.getDeletedAt()).isEqualTo(NOW);
        assertThat(user.isWithdrawn()).isTrue();
    }

    @Test
    @DisplayName("withdraw: uid와 역할은 바뀌지 않는다(판매자도 역할 유지)")
    void withdraw_keepsUidAndRole() {
        User seller = userWithUid(9L);
        seller.becomeSeller();

        seller.withdraw(NOW, "x");

        assertThat(seller.getUid()).isEqualTo(9L);
        assertThat(seller.getRole()).isEqualTo(Role.SELLER);
    }

    @Test
    @DisplayName("withdraw: 이미 탈퇴한 사용자에게 다시 호출하면 예외이고 기존 값은 그대로다")
    void withdraw_twice_throwsAndKeepsFirstValues() {
        User user = userWithUid(7L);
        user.withdraw(NOW, "first");

        assertThatThrownBy(() -> user.withdraw(NOW.plusDays(1), "second"))
                .isInstanceOf(IllegalStateException.class);

        assertThat(user.getDeletedAt()).isEqualTo(NOW);
        assertThat(user.getPassword()).isEqualTo("first");
    }

    @Test
    @DisplayName("익명화한 이메일은 users.email 길이 제한(100자) 안에 들어간다(uid가 가장 큰 경우)")
    void withdraw_emailFitsColumnLength() {
        User user = userWithUid(Long.MAX_VALUE);

        user.withdraw(NOW, "x");

        assertThat(user.getEmail().length()).isLessThanOrEqualTo(100);
    }
}
