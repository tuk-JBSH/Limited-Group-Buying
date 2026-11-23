package com.groupbuying.domain.address;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AddressRepository extends JpaRepository<Address, Long>{
    List<Address> findAllByUserUidOrderByAddressNumAsc(Long uid);
    Optional<Address> findByAddressNumAndUserUid(Long addressNum, Long uid);

    @Modifying
    @Query("DELETE FROM Address a WHERE a.user.uid = :uid")
    void deleteAllByUid(@Param("uid") Long uid);
}

