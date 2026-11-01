package com.groupbuying.domain.groupbuying.dto;

/*
    §3.3 content의 항목
    gid, round, product{pid, name, basePrice}, storeName,
    qtyLimited, qtySold, remainingQty, priceGroupbuying,
    discountRate, startAt, endAt, status
 */

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingStatus;
import com.groupbuying.domain.product.Product;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
public class GroupBuyingListItemResponse {
    private final Long gid;
    private final int round;
    private final ProductSummary product;
    private final String storeName;
    private final int qtyLimited, qtySold, remainingQty;
    private final int priceGroupbuying;
    private final double discountRate;
    private final LocalDateTime startAt, endAt;
    private final GroupBuyingStatus status;

    private GroupBuyingListItemResponse(Long gid, int round, ProductSummary product, String storeName,
                                        int qtyLimited, int qtySold, int remainingQty,
                                        int priceGroupbuying, double discountRate,
                                        LocalDateTime startAt, LocalDateTime endAt, GroupBuyingStatus status) {
        this.gid = gid;
        this.round = round;
        this.product = product;
        this.storeName = storeName;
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
        private final String name;
        private final int basePrice;

        private ProductSummary(Long pid, String name, int basePrice) {
            this.pid = pid;
            this.name = name;
            this.basePrice = basePrice;
        }
    }

    public static GroupBuyingListItemResponse from(GroupBuying groupBuying, LocalDateTime now) {
        Product prod = groupBuying.getProduct();
        ProductSummary product = new ProductSummary(prod.getPid(),
                prod.getName(), prod.getBasePrice());

        return new GroupBuyingListItemResponse(groupBuying.getGid(), groupBuying.getRound(), product,
                groupBuying.getSeller().getStoreName(), groupBuying.getQtyLimited(), groupBuying.getQtySold(), groupBuying.remainingQty(),
                groupBuying.getPriceGroupbuying(), groupBuying.getDiscountRate(), groupBuying.getStartAt(),
                groupBuying.getEndAt(), groupBuying.checkValidGroupBuyingStatus(now));
    }

}
