package com.groupbuying.domain.user;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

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
}
