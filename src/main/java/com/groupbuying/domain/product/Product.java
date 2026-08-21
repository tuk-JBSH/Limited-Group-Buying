package com.groupbuying.domain.product;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "products")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long pid;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false)
    private Integer basePrice;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Builder
    public Product(String name, Integer basePrice, String description) {
        this.name = name;
        this.basePrice = basePrice;
        this.description = description;
    }
}
