package com.groupbuying.domain.groupbuying;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface GroupBuyingRepository extends JpaRepository<GroupBuying, Long> {
    boolean existsBySellerSidAndProductPidAndRound(Long sid, Long pid, int round);
}
