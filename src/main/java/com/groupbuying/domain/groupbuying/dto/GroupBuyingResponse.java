package com.groupbuying.domain.groupbuying.dto;

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingStatus;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
public class GroupBuyingResponse {
    private final Long gid;
    private final Long sid;
    private final Long pid;
    private final int round;
    private final int qtyLimited;
    private final int qtySold;
    private final int priceGroupbuying;
    private final double discountRate;
    private final LocalDateTime startAt;
    private final LocalDateTime endAt;
    private final GroupBuyingStatus status;

    private GroupBuyingResponse(Long gid, Long sid, Long pid, int round, int qtyLimited, int qtySold,
                                int priceGroupbuying, double discountRate, LocalDateTime startAt,
                                LocalDateTime endAt, GroupBuyingStatus status) {
        this.gid = gid;
        this.sid = sid;
        this.pid = pid;
        this.round = round;
        this.qtyLimited = qtyLimited;
        this.qtySold = qtySold;
        this.priceGroupbuying = priceGroupbuying;
        this.discountRate = discountRate;
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = status;
    }

    public static GroupBuyingResponse from(GroupBuying groupBuying, LocalDateTime now) {
        return new GroupBuyingResponse(groupBuying.getGid(), groupBuying.getSeller().getSid(),
                groupBuying.getProduct().getPid(), groupBuying.getRound(), groupBuying.getQtyLimited(),
                groupBuying.getQtySold(), groupBuying.getPriceGroupbuying(), groupBuying.getDiscountRate(),
                groupBuying.getStartAt(), groupBuying.getEndAt(),
                groupBuying.checkValidGroupBuyingStatus(now)) ;
    }
}
