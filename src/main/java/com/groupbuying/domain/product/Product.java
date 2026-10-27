package com.groupbuying.domain.product;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Getter
    private Long pid;
    @Getter @Column(nullable = false, length = 100)
    private String name;
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    @Getter
    private ProductCategory category;
    @Getter
    private int basePrice;
    @Getter
    @Column(nullable = true, length = 1000)
    private String description;

    @Builder
    private Product(String name, ProductCategory category, int basePrice, String description) {
        this.name = name;
        this.category = category;
        this.basePrice = basePrice;
        this.description = description;
    }

}
