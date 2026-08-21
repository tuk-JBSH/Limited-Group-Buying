package com.groupbuying.domain.order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Page<Order> findByUid(Long uid, Pageable pageable);

    List<Order> findByGid(Long gid);

    long countByGidAndUid(Long gid, Long uid);
}
