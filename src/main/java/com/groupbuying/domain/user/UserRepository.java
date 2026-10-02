package com.groupbuying.domain.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository // 써주는게 프레임워크 입장에서 좋다고 함.
public interface UserRepository extends JpaRepository<User, String> {
    boolean existsByEmail(String email);
}