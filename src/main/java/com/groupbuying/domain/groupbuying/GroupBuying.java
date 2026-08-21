package com.groupbuying.domain.groupbuying;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "groupbuyings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GroupBuying {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long gid;

    @Column(nullable = false)
    private Long sid;

    @Column(nullable = false)
    private Long pid;

    @Column(nullable = false)
    private Integer round;

    @Column(name = "qty_limited", nullable = false)
    private Integer qtyLimited;

    @Column(name = "qty_sold", nullable = false)
    private Integer qtySold;

    @Column(name = "price_groupbuying", nullable = false)
    private Integer priceGroupbuying;

    @Column(name = "discount_rate", nullable = false)
    private Double discountRate;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private GroupBuyingStatus status;

    @Builder
    public GroupBuying(Long sid, Long pid, Integer round, Integer qtyLimited, Integer qtySold,
                       Integer priceGroupbuying, Double discountRate,
                       LocalDateTime startAt, LocalDateTime endAt, GroupBuyingStatus status) {
        this.sid = sid;
        this.pid = pid;
        this.round = round;
        this.qtyLimited = qtyLimited;
        this.qtySold = (qtySold != null) ? qtySold : 0;
        this.priceGroupbuying = priceGroupbuying;
        this.discountRate = discountRate;
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = (status != null) ? status : GroupBuyingStatus.UPCOMING;
    }

    public int getRemainingQty() {
        return this.qtyLimited - this.qtySold;
    }

    public boolean hasStock(int quantity) {
        return getRemainingQty() >= quantity;
    }

    public void increaseQtySold(int quantity) {
        this.qtySold += quantity;
        if (this.qtySold >= this.qtyLimited) {
            this.status = GroupBuyingStatus.SOLD_OUT;
        }
    }

    public void decreaseQtySold(int quantity) {
        this.qtySold = Math.max(0, this.qtySold - quantity);
        if (this.status == GroupBuyingStatus.SOLD_OUT && getRemainingQty() > 0) {
            this.status = GroupBuyingStatus.ONGOING;
        }
    }

    public void updateStatus(GroupBuyingStatus status) {
        this.status = status;
    }
}
