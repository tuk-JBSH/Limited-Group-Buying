package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 엔티티의 순수 도메인 규칙(상태 계산, 잔여 수량, 초기값)을 DB 없이 검증한다.
class GroupBuyingTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 8, 21, 10, 0, 0);
    private static final LocalDateTime END = LocalDateTime.of(2026, 8, 21, 18, 0, 0);

    private GroupBuying groupBuying(int qtyLimited, int qtySold) {
        GroupBuying groupBuying = GroupBuying.builder()
                .round(1).qtyLimited(qtyLimited).priceGroupbuying(99000).discountRate(34.0)
                .startAt(START).endAt(END).build();
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying;
    }

    @Test
    @DisplayName("개설 직후에는 판매 수량 0, 저장 상태 UPCOMING이다")
    void created_startsWithZeroSoldAndUpcoming() {
        GroupBuying created = GroupBuying.builder()
                .round(1).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(START).endAt(END).build();

        assertThat(created.getQtySold()).isZero();
        assertThat(created.getStatus()).isEqualTo(GroupBuyingStatus.UPCOMING);
        assertThat(created.remainingQty()).isEqualTo(100);
    }

    @Test
    @DisplayName("오픈 시각 1초 전까지는 UPCOMING")
    void status_beforeStart_isUpcoming() {
        assertThat(groupBuying(100, 0).checkValidGroupBuyingStatus(START.minusSeconds(1)))
                .isEqualTo(GroupBuyingStatus.UPCOMING);
    }

    @Test
    @DisplayName("오픈 시각 정각에 도달하면 ONGOING (경계 포함)")
    void status_exactlyAtStart_isOngoing() {
        assertThat(groupBuying(100, 0).checkValidGroupBuyingStatus(START))
                .isEqualTo(GroupBuyingStatus.ONGOING);
    }

    @Test
    @DisplayName("진행 중(오픈 후, 마감 전, 재고 있음)은 ONGOING")
    void status_midPeriod_isOngoing() {
        assertThat(groupBuying(100, 45).checkValidGroupBuyingStatus(START.plusHours(1)))
                .isEqualTo(GroupBuyingStatus.ONGOING);
    }

    @Test
    @DisplayName("마감 시각 1초 전까지는 ONGOING")
    void status_justBeforeEnd_isOngoing() {
        assertThat(groupBuying(100, 99).checkValidGroupBuyingStatus(END.minusSeconds(1)))
                .isEqualTo(GroupBuyingStatus.ONGOING);
    }

    @Test
    @DisplayName("마감 시각 정각에 도달하면 ENDED (경계 포함)")
    void status_exactlyAtEnd_isEnded() {
        assertThat(groupBuying(100, 45).checkValidGroupBuyingStatus(END))
                .isEqualTo(GroupBuyingStatus.ENDED);
    }

    @Test
    @DisplayName("마감 이후는 ENDED")
    void status_afterEnd_isEnded() {
        assertThat(groupBuying(100, 45).checkValidGroupBuyingStatus(END.plusDays(1)))
                .isEqualTo(GroupBuyingStatus.ENDED);
    }

    @Test
    @DisplayName("진행 중 재고가 모두 소진되면 SOLD_OUT")
    void status_soldOutBeforeEnd_isSoldOut() {
        assertThat(groupBuying(100, 100).checkValidGroupBuyingStatus(START.plusHours(1)))
                .isEqualTo(GroupBuyingStatus.SOLD_OUT);
        assertThat(groupBuying(100, 101).checkValidGroupBuyingStatus(START.plusHours(1)))
                .isEqualTo(GroupBuyingStatus.SOLD_OUT);
    }

    @Test
    @DisplayName("품절 상태에서도 마감 시각이 지나면 ENDED가 우선한다")
    void status_soldOutAndEnded_isEnded() {
        assertThat(groupBuying(100, 100).checkValidGroupBuyingStatus(END))
                .isEqualTo(GroupBuyingStatus.ENDED);
        assertThat(groupBuying(100, 100).checkValidGroupBuyingStatus(END.plusMinutes(1)))
                .isEqualTo(GroupBuyingStatus.ENDED);
    }

    @Test
    @DisplayName("잔여 수량은 qtyLimited - qtySold")
    void remainingQty_isLimitedMinusSold() {
        assertThat(groupBuying(100, 45).remainingQty()).isEqualTo(55);
        assertThat(groupBuying(100, 100).remainingQty()).isZero();
    }
}
