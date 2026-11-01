package com.groupbuying.domain.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ProductSellerRepository extends JpaRepository<ProductSeller, Long> {
    boolean existsBySellerSidAndProductPid(Long sid, Long pid);
}
