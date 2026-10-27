package com.groupbuying.domain.seller.dto;

import com.groupbuying.domain.seller.Seller;
import lombok.Getter;

@Getter
public class SellerResponse {
    private final Long sid;
    private final String businessNum;
    private final String storeName;


    private SellerResponse(Long sid, String businessNum, String address) {
        this.sid = sid;
        this.businessNum = businessNum;
        this.storeName = address;
    }

    public static SellerResponse from(Seller seller) {
        return new SellerResponse(seller.getSid(), seller.getBusinessNum(), seller.getStoreName());
    }
}
