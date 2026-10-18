package com.groupbuying.domain.address;

import com.groupbuying.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)

public class Address {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Getter
    private Long addressNum;

    @Getter
    @Column(nullable = false, length = 255)
    private String address;

    @JoinColumn(name = "uid", nullable = false) @ManyToOne(fetch = FetchType.LAZY)
    private User user;

    @Builder
    private Address(String address, User user) {
        this.address = address;
        this.user = user;
    }
}