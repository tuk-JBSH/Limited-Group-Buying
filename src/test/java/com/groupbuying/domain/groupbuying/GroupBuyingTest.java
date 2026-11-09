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

    @Test
    @DisplayName("reserveStock: 수량만큼 판매 수량이 늘고 잔여 수량이 줄어든다")
    void reserveStock_increasesSold() {
        GroupBuying groupBuying = groupBuying(100, 45);

        groupBuying.reserveStock(3);

        assertThat(groupBuying.getQtySold()).isEqualTo(48);
        assertThat(groupBuying.remainingQty()).isEqualTo(52);
    }

    @Test
    @DisplayName("reserveStock: 잔여 수량과 같은 수량은 가능하고 SOLD_OUT이 된다 (경계)")
    void reserveStock_exactlyRemaining_succeedsAndSoldOut() {
        GroupBuying groupBuying = groupBuying(100, 99);

        groupBuying.reserveStock(1);

        assertThat(groupBuying.getQtySold()).isEqualTo(100);
        assertThat(groupBuying.checkValidGroupBuyingStatus(START.plusHours(1))).isEqualTo(GroupBuyingStatus.SOLD_OUT);
    }

    @Test
    @DisplayName("reserveStock: 잔여 수량보다 1 많으면 OUT_OF_STOCK이고 판매 수량은 그대로다")
    void reserveStock_overRemaining_throwsAndKeepsSold() {
        GroupBuying groupBuying = groupBuying(100, 99);

        assertThatThrownBy(() -> groupBuying.reserveStock(2)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.OUT_OF_STOCK);
        assertThat(groupBuying.getQtySold()).isEqualTo(99);
    }

    @Test
    @DisplayName("reserveStock: 이미 품절이면 1개도 OUT_OF_STOCK")
    void reserveStock_whenSoldOut_throws() {
        GroupBuying groupBuying = groupBuying(100, 100);

        assertThatThrownBy(() -> groupBuying.reserveStock(1)).isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.OUT_OF_STOCK);
        assertThat(groupBuying.getQtySold()).isEqualTo(100);
    }

    @Test
    @DisplayName("reserveStock: 0 이하 수량은 IllegalArgumentException이고 판매 수량은 그대로다 (재고가 있어도, 없어도)")
    void reserveStock_nonPositive_throwsIllegalArgument() {
        GroupBuying hasStock = groupBuying(100, 10);
        GroupBuying soldOut = groupBuying(100, 100);

        for (int qty : new int[]{0, -1, -5}) {
            assertThatThrownBy(() -> hasStock.reserveStock(qty)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> soldOut.reserveStock(qty)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(hasStock.getQtySold()).isEqualTo(10);
        assertThat(soldOut.getQtySold()).isEqualTo(100);
    }

    @Test
    @DisplayName("releaseStock: 수량만큼 판매 수량이 줄고, 품절이었다면 다시 ONGOING이 된다")
    void releaseStock_decreasesSold_andRestoresFromSoldOut() {
        GroupBuying groupBuying = groupBuying(100, 100);
        LocalDateTime now = START.plusHours(1);
        assertThat(groupBuying.checkValidGroupBuyingStatus(now)).isEqualTo(GroupBuyingStatus.SOLD_OUT);

        groupBuying.releaseStock(1);

        assertThat(groupBuying.getQtySold()).isEqualTo(99);
        assertThat(groupBuying.checkValidGroupBuyingStatus(now)).isEqualTo(GroupBuyingStatus.ONGOING);
    }

    @Test
    @DisplayName("releaseStock: 판매 수량 전체를 되돌릴 수 있다 (경계, 0이 된다)")
    void releaseStock_allSold_goesToZero() {
        GroupBuying groupBuying = groupBuying(100, 3);

        groupBuying.releaseStock(3);

        assertThat(groupBuying.getQtySold()).isZero();
    }

    @Test
    @DisplayName("releaseStock: 판매 수량보다 많이 되돌리면 IllegalStateException이고 음수가 되지 않는다")
    void releaseStock_overSold_throwsIllegalState() {
        GroupBuying groupBuying = groupBuying(100, 3);

        assertThatThrownBy(() -> groupBuying.releaseStock(4)).isInstanceOf(IllegalStateException.class);
        assertThat(groupBuying.getQtySold()).isEqualTo(3);
    }

    @Test
    @DisplayName("releaseStock: 0 이하 수량은 IllegalArgumentException (판매 수량이 0이어도)")
    void releaseStock_nonPositive_throwsIllegalArgument() {
        GroupBuying groupBuying = groupBuying(100, 3);
        GroupBuying nothingSold = groupBuying(100, 0);

        for (int qty : new int[]{0, -1}) {
            assertThatThrownBy(() -> groupBuying.releaseStock(qty)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> nothingSold.releaseStock(qty)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(groupBuying.getQtySold()).isEqualTo(3);
    }

    @Test
    @DisplayName("예약 후 같은 수량을 반환하면 원래 상태로 돌아온다")
    void reserveThenRelease_restoresOriginal() {
        GroupBuying groupBuying = groupBuying(100, 45);

        groupBuying.reserveStock(5);
        groupBuying.releaseStock(5);

        assertThat(groupBuying.getQtySold()).isEqualTo(45);
    }
}
