package com.groupbuying.domain.address;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.address.dto.AddressRegisterRequest;
import com.groupbuying.domain.address.dto.AddressResponse;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/*
API 명세 §2.4 [POST] 배송지 등록: 요청 { "address": "..." },
응답 201 data: { "addressNum": 101, "address": "..." },
검증 address 필수·255자. 소유자(uid)는 인증 토큰의 사용자.
API 명세 §2.5 [GET] 내 배송지 목록 조회: 인증 토큰의 사용자가 등록한 배송지 목록,
없으면 빈 배열([]) 200 OK, 정렬은 addressNum 오름차순.
API 명세 §1.1: 서버는 보안 컨텍스트(JWT)의 uid를 확인하여 요청자 본인의 데이터만 필터링한다.
 */

@Service
@RequiredArgsConstructor
public class AddressService {
    private final AddressRepository addressRepository;
    private final UserRepository userRepository;

    // uid와 AddressRegisterRequest를 받아 Address를 만들어 저장하고 AddressResponse를 반환
    @Transactional
    public AddressResponse registerAddress(Long uid, AddressRegisterRequest addressRegisterRequest) {
        User user = userRepository.findById(uid).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        String addr = addressRegisterRequest.getAddress();
        Address address = Address.builder().address(addr).user(user).build();

        return AddressResponse.from(addressRepository.save(address));
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> getAddresses(Long uid) {
        return addressRepository.findAllByUserUidOrderByAddressNumAsc(uid)
                .stream().map(AddressResponse::from).toList();
    }

    @Transactional
    public AddressResponse deleteAddress(Long uid, Long addressNum){
        Address addr = addressRepository.findByAddressNumAndUserUid(addressNum, uid)
                .orElseThrow(()-> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        AddressResponse res = AddressResponse.from(addr);
        addressRepository.delete(addr);

        return res;
    }



}