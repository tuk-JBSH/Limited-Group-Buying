package com.groupbuying.domain.product;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "product_sellers")
@IdClass(ProductSeller.ProductSellerId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductSeller {

    @Id
    @Column(nullable = false)
    private Long sid;

    @Id
    @Column(nullable = false)
    private Long pid;

    @Builder
    public ProductSeller(Long sid, Long pid) {
        this.sid = sid;
        this.pid = pid;
    }

    @Getter
    @NoArgsConstructor
    public static class ProductSellerId implements Serializable {
        private Long sid;
        private Long pid;

        public ProductSellerId(Long sid, Long pid) {
            this.sid = sid;
            this.pid = pid;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProductSellerId that)) return false;
            return Objects.equals(sid, that.sid) && Objects.equals(pid, that.pid);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sid, pid);
        }
    }
}
