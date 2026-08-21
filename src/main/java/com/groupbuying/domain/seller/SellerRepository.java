package com.groupbuying.domain.seller;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SellerRepository extends JpaRepository<Seller, Long> {
    Optional<Seller> findByUid(Long uid);
    boolean existsByBusinessnum(String businessnum);
}
