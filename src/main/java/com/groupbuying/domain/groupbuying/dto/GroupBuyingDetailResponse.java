package com.groupbuying.domain.groupbuying.dto;

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingStatus;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.seller.Seller;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
public class GroupBuyingDetailResponse {
    private final Long gid;
    private final int round;
    private final ProductSummary product; // productSummary X - json 명세에 맞춰야함
    private final SellerSummary seller;
    private final int qtyLimited, qtySold, remainingQty;
    private final int priceGroupbuying;
    private final double discountRate;
    private final LocalDateTime startAt, endAt;
    private final GroupBuyingStatus status;


    private GroupBuyingDetailResponse(Long gid, int round, ProductSummary product, SellerSummary seller,
                                     int qtyLimited, int qtySold, int remainingQty,
                                     int priceGroupbuying, double discountRate,
                                     LocalDateTime startAt, LocalDateTime endAt, GroupBuyingStatus status) {
        this.gid = gid;
        this.round = round;
        this.product = product;
        this.seller = seller;
        this.qtyLimited = qtyLimited;
        this.qtySold = qtySold;
        this.remainingQty = remainingQty;
        this.priceGroupbuying = priceGroupbuying;
        this.discountRate = discountRate;
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = status;
    }

    @Getter
    public static class ProductSummary {
        private final Long pid;
        private final int basePrice;
        private final String name;
        private final String description;
        private ProductSummary(Long pid, int basePrice, String name, String description) {
            this.pid = pid;
            this.basePrice = basePrice;
            this.name = name;
            this.description = description;
        }
    }

    @Getter
    public static class SellerSummary {
        private final Long sid;
        private final String storeName;

        private SellerSummary(Long sid, String storeName) {
            this.sid = sid;
            this.storeName = storeName;
        }
    }

    public static GroupBuyingDetailResponse from(GroupBuying groupBuying, LocalDateTime now) {
        Product prod = groupBuying.getProduct();
        Seller slr = groupBuying.getSeller();

        ProductSummary product = new ProductSummary(prod.getPid(), prod.getBasePrice(),
                prod.getName(), prod.getDescription());
        SellerSummary seller = new SellerSummary(slr.getSid(), slr.getStoreName());


        return new GroupBuyingDetailResponse(groupBuying.getGid(), groupBuying.getRound(), product,
                seller, groupBuying.getQtyLimited(), groupBuying.getQtySold(), groupBuying.remainingQty(),
                groupBuying.getPriceGroupbuying(), groupBuying.getDiscountRate(), groupBuying.getStartAt(),
                groupBuying.getEndAt(), groupBuying.checkValidGroupBuyingStatus(now));
    }
}
