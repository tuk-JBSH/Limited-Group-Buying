package com.groupbuying.domain.user;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

// V8 마이그레이션(users.deleted_at)과 엔티티 매핑이 맞는지: ddl-auto=validate로 컨텍스트가 뜨고, 값이 저장·조회된다.
@SpringBootTest
@Transactional
class UserWithdrawPersistenceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 20, 15, 30, 0, 123456000);

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EntityManager entityManager;

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("홍길동").build());
    }

    private User reload(Long uid) {
        entityManager.flush();
        entityManager.clear();
        return userRepository.findById(uid).orElseThrow();
    }

    @Test
    @DisplayName("탈퇴 전 사용자의 deleted_at은 NULL로 저장된다")
    void newUser_deletedAtIsNull() {
        User saved = saveUser("a@abc.com");

        User found = reload(saved.getUid());

        assertThat(found.getDeletedAt()).isNull();
        assertThat(found.isWithdrawn()).isFalse();
    }

    @Test
    @DisplayName("탈퇴 후 익명화 값과 deleted_at(마이크로초 포함)이 DB에 저장된다")
    void withdraw_isPersisted() {
        User saved = saveUser("a@abc.com");
        saved.withdraw(NOW, "unusable-hash");

        User found = reload(saved.getUid());

        assertThat(found.isWithdrawn()).isTrue();
        assertThat(found.getDeletedAt()).isEqualTo(NOW);
        assertThat(found.getEmail()).isEqualTo("deleted-" + saved.getUid() + "@deleted.invalid");
        assertThat(found.getName()).isEqualTo("탈퇴한 회원");
        assertThat(found.getPassword()).isEqualTo("unusable-hash");
    }

    @Test
    @DisplayName("탈퇴하면 원래 이메일이 풀려서 같은 이메일로 다시 가입할 수 있다(uk_users_email과 충돌 없음)")
    void withdraw_freesOriginalEmail() {
        User first = saveUser("same@abc.com");
        first.withdraw(NOW, "x");
        entityManager.flush();

        User second = saveUser("same@abc.com");
        entityManager.flush();

        assertThat(second.getUid()).isNotEqualTo(first.getUid());
        assertThat(userRepository.existsByEmail("same@abc.com")).isTrue();
    }
}
