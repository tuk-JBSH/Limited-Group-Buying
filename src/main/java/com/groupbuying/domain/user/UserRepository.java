package com.groupbuying.domain.user;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByEmail(String email);
    Optional<User> findByEmail(String email);
    boolean existsByUidAndDeletedAtIsNull(Long uid);

    @Query("""
           SELECT u FROM User u WHERE u.uid = :uid
           """)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findByUidOnPessimisticLock(@Param("uid") Long uid);


}