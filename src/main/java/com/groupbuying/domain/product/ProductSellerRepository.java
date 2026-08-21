package com.groupbuying.domain.product;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProductSellerRepository extends JpaRepository<ProductSeller, ProductSeller.ProductSellerId> {
    List<ProductSeller> findBySid(Long sid);
    List<ProductSeller> findByPid(Long pid);
}
