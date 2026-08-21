package com.groupbuying.domain.address;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "addresses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Address {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long addressnum;

    @Column(nullable = false)
    private Long uid;

    @Column(nullable = false, length = 255)
    private String address;

    @Builder
    public Address(Long uid, String address) {
        this.uid = uid;
        this.address = address;
    }
}
