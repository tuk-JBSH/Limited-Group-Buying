package com.groupbuying.domain.seller;

import com.groupbuying.domain.user.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)

public class Seller {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Getter
    private Long sid;

    @JoinColumn(name = "uid", nullable = false, unique = true) @OneToOne(fetch = FetchType.LAZY)
    private User user;

    @Getter
    @Column(nullable = false, unique = true)
    private String businessNum; // aaa-bbb-ccc 형태

    @Getter
    @Column(nullable = false, length = 100)
    private String storeName;

    @Builder
    private Seller(String businessNum, String storeName, User user) {
        this.businessNum = businessNum;
        this.storeName = storeName;
        this.user = user;
    }
}
