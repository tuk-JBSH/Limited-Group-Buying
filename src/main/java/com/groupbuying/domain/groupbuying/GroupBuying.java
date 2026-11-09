package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.seller.Seller;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/*
    §3.4 유효 상태 판정: ① now ≥ endAt이면 ENDED ② 아니면 qtySold ≥ qtyLimited이면 SOLD_OUT ③ 아니면 now < startAt이면 UPCOMING ④ 그 외 ONGOING. (ENDED가 가장 우선, 품절 상태에서도 마감이 지나면 ENDED.)
    §3.3~3.4: remainingQty는 저장하지 않고 qtyLimited - qtySold로 계산.
    §5.1: start_at 도달 시 ONGOING, end_at 도달 시 ENDED.
*/

@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"sid", "pid", "round"}))
public class GroupBuying {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Getter
    private Long gid;
    @JoinColumn(name = "sid", nullable = false)
    @ManyToOne(fetch = FetchType.LAZY) @Getter
    private Seller seller;
    @JoinColumn(name = "pid", nullable = false)
    @ManyToOne(fetch = FetchType.LAZY) @Getter
    private Product product;
    @Getter
    private int round;
    @Getter
    private int qtyLimited;
    @Getter
    private int qtySold;
    @Getter
    private int priceGroupbuying;
    @Getter
    private double discountRate;
    @Getter
    @Column(nullable = false)
    private LocalDateTime startAt;
    @Getter
    @Column(nullable = false)
    private LocalDateTime endAt;

    @Getter
    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private GroupBuyingStatus status;

    @Builder
    private GroupBuying(Seller seller, Product product, int round, int qtyLimited,
                        int priceGroupbuying, double discountRate,
                        LocalDateTime startAt, LocalDateTime endAt) {
        this.seller = seller;
        this.product = product;
        this.round = round;
        this.qtyLimited = qtyLimited;
        this.qtySold = 0;
        this.priceGroupbuying = priceGroupbuying;
        this.discountRate = discountRate;
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = GroupBuyingStatus.UPCOMING;
    }

    public GroupBuyingStatus checkValidGroupBuyingStatus(LocalDateTime now){
        if(!now.isBefore(endAt)){ // now >= endAt
            return GroupBuyingStatus.ENDED;
        } else if (qtySold >= qtyLimited) {
            return GroupBuyingStatus.SOLD_OUT;
        } else if(now.isBefore(startAt)){
            return GroupBuyingStatus.UPCOMING;
        }
        else {
            return GroupBuyingStatus.ONGOING;
        }
    }

    public int remainingQty(){
        return qtyLimited - qtySold;
    }

    public void reserveStock(int qty){
        if(qty > remainingQty()) throw new BusinessException(ErrorCode.OUT_OF_STOCK);
        else if(qty < 1) throw new IllegalArgumentException();
        qtySold += qty;
    }
    public void releaseStock(int qty){
        if(qty < 1)  throw new IllegalArgumentException();
        else if(qty > qtySold) throw new IllegalStateException();
        qtySold -= qty;
    }
}
