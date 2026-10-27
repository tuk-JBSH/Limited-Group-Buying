package com.groupbuying.domain.product;

/*
PRODUCT_SELLER
{
    bigint id PK "취급 관계 고유 식별자 (대리 키, sid+pid는 UNIQUE)",
    bigint sid FK "판매자 식별자",
    bigint pid FK "상품 식별자"
},
    SELLER ||--o{ PRODUCT_SELLER,
    PRODUCT ||--o{ PRODUCT_SELLER
 */

import com.groupbuying.domain.seller.Seller;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"sid", "pid"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
public class ProductSeller {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Getter
    private Long id;
    @Getter
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "sid", nullable = false)
    private Seller seller;
    @Getter
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "pid", nullable = false)
    private Product product;

    @Builder
    private ProductSeller(Seller seller, Product product) {
        this.seller = seller;
        this.product = product;
    }
}
