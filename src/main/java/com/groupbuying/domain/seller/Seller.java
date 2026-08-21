package com.groupbuying.domain.seller;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "sellers")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Seller {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long sid;

    @Column(nullable = false, unique = true)
    private Long uid;

    @Column(nullable = false, unique = true, length = 50)
    private String businessnum;

    @Column(nullable = false, length = 100)
    private String storename;

    @Builder
    public Seller(Long uid, String businessnum, String storename) {
        this.uid = uid;
        this.businessnum = businessnum;
        this.storename = storename;
    }
}
