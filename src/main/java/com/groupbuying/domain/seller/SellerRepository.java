package com.groupbuying.domain.seller;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SellerRepository extends JpaRepository<Seller, Long>{
    boolean existsByUserUid(Long uid);
    boolean existsByBusinessNum(String businessNum);
    Optional<Seller> findByUserUid(Long uid);
}