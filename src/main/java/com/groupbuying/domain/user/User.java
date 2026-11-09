package com.groupbuying.domain.user;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long uid; // Nullable 래퍼타입

    @Column(nullable = false, unique = true, length = 100)
    private String email;

    @Column(nullable = false)               // 해시 저장 예정이라 길이는 넉넉히
    private String password;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    @Getter
    @Enumerated(EnumType.STRING)
    private Role role;

    @Builder
    private User(String email, String password, String name, Role role) {
        this.email = email;
        this.password = password;
        this.name = name;
        this.role = (role == null) ? Role.USER : role;
    }
    public void becomeSeller() {
        this.role = Role.SELLER;
    }

    @PrePersist
    void prePersist() {
        createdAt = LocalDateTime.now();
    }
}