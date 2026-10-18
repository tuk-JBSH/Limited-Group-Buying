package com.groupbuying.domain.address.dto;

import com.groupbuying.domain.address.Address;
import lombok.Getter;

@Getter
public class AddressResponse {
    private final Long addressNum;
    private final String address;


    private AddressResponse(Long addressNum, String address) {
        this.addressNum = addressNum;
        this.address = address;
    }

    public static AddressResponse from(Address address) {
        return new AddressResponse(address.getAddressNum(), address.getAddress());
    }
}
