package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.common.response.CursorResponse;
import com.groupbuying.common.response.PageResponse;
import com.groupbuying.domain.groupbuying.dto.GroupBuyingListItemResponse;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// feed(커서) 서비스: 끝까지 따라가면 offset 목록과 같은 순서·같은 집합이어야 한다.
// 서비스가 내부에서 현재 시각을 쓰므로, 상태가 중간에 바뀌지 않게 시각은 현재 기준 하루 단위로 멀리 둔다. 동점은 일부러 만든다.
@SpringBootTest
@Transactional
class GroupBuyingFeedServiceTest {

    private static final GroupBuyingStatus[] STATUSES = {null, GroupBuyingStatus.UPCOMING, GroupBuyingStatus.ONGOING,
            GroupBuyingStatus.SOLD_OUT, GroupBuyingStatus.ENDED};

    @Autowired
    private GroupBuyingService service;
    @Autowired
    private GroupBuyingRepository repository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private EntityManager entityManager;

    private Seller seller;
    private Product product;
    private int round;
    private final LocalDateTime base = LocalDateTime.now();

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder().email("f@abc.com").password("hashed").name("피드").build());
        seller = sellerRepository.save(Seller.builder().businessNum("777-77-77777").storeName("상점").user(user).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        round = 0;
        seed();
    }

    private void seed() {
        LocalDateTime[] starts = {base.minusDays(5), base.minusDays(3), base.minusDays(3), base.minusDays(1), base.plusDays(1), base.plusDays(1), base.plusDays(2)};
        LocalDateTime[] ends = {base.minusDays(2), base.minusDays(2), base.plusDays(1), base.plusDays(3), base.plusDays(3)};
        int[] sold = {0, 50, 100};
        for (LocalDateTime start : starts) {
            for (LocalDateTime end : ends) {
                if (!start.isBefore(end)) continue;
                for (int qty : sold) {
                    for (int copy = 0; copy < 2; copy++) {          // 같은 (start, end)가 두 건
                        GroupBuying gb = repository.save(GroupBuying.builder().seller(seller).product(product)
                                .round(++round).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                                .startAt(start).endAt(end).build());
                        ReflectionTestUtils.setField(gb, "qtySold", qty);
                    }
                }
            }
        }
        entityManager.flush();
        entityManager.clear();
    }

    private List<Long> walkOffset(GroupBuyingStatus status) {
        List<Long> all = new ArrayList<>();
        for (int page = 0; ; page++) {
            PageResponse<GroupBuyingListItemResponse> res = service.getGroupBuyings(status, page, 7);
            res.getContent().forEach(i -> all.add(i.getGid()));
            if (res.isLast()) return all;
        }
    }

    private List<Long> walkFeed(GroupBuyingStatus status, int size) {
        List<Long> all = new ArrayList<>();
        String cursor = null;
        for (int guard = 0; guard < 1000; guard++) {
            CursorResponse<GroupBuyingListItemResponse> res = service.getGroupBuyingFeed(status, cursor, size);
            assertThat(res.getContent()).isNotNull().hasSizeLessThanOrEqualTo(size);
            res.getContent().forEach(i -> all.add(i.getGid()));
            if (!res.isHasNext()) {
                assertThat(res.getNextCursor()).as("마지막 페이지의 nextCursor").isNull();
                return all;
            }
            assertThat(res.getNextCursor()).as("다음 페이지가 있으면 nextCursor가 있다").isNotNull();
            assertThat(res.getContent()).as("다음 페이지가 있으면 content는 size건").hasSize(size);
            cursor = res.getNextCursor();
        }
        throw new AssertionError("커서가 전진하지 않음(끝나지 않는 반복)");
    }

    @Test
    @DisplayName("모든 상태에서 feed를 끝까지 따라가면 offset 목록과 같은 순서·같은 집합이고 중복이 없다 (페이지 크기 1·2·3·7·100)")
    void feed_walk_equalsOffsetWalk() {
        for (GroupBuyingStatus status : STATUSES) {
            List<Long> expected = walkOffset(status);
            assertThat(expected).as("상태 %s 데이터가 있어야 비교가 의미 있다", status).isNotEmpty();
            for (int size : new int[]{1, 2, 3, 7, 100}) {
                assertThat(walkFeed(status, size)).as("상태 %s, size %d", status, size)
                        .doesNotHaveDuplicates().containsExactlyElementsOf(expected);
            }
        }
    }

    @Test
    @DisplayName("결과가 size 이하이면 한 번에 끝나고 nextCursor는 null, content는 비어 있지 않다")
    void feed_lastPage_hasContentAndNoCursor() {
        CursorResponse<GroupBuyingListItemResponse> res = service.getGroupBuyingFeed(GroupBuyingStatus.UPCOMING, null, 100);

        assertThat(res.isHasNext()).isFalse();
        assertThat(res.getNextCursor()).isNull();
        assertThat(res.getContent()).isNotEmpty();
    }

    @Test
    @DisplayName("size가 정확히 항목 수와 같으면 hasNext=false (size+1건을 읽어 판단)")
    void feed_exactFit_hasNoNext() {
        int total = walkOffset(GroupBuyingStatus.SOLD_OUT).size();

        CursorResponse<GroupBuyingListItemResponse> res = service.getGroupBuyingFeed(GroupBuyingStatus.SOLD_OUT, null, total > 100 ? 100 : total);

        if (total <= 100) {
            assertThat(res.isHasNext()).isFalse();
            assertThat(res.getContent()).hasSize(total);
        }
    }

    @Test
    @DisplayName("ENDED는 종료 일시 내림차순, 나머지는 시작 일시 내림차순으로 나온다")
    void feed_order_followsSortKeys() {
        List<GroupBuyingListItemResponse> ended = service.getGroupBuyingFeed(GroupBuyingStatus.ENDED, null, 100).getContent();
        List<GroupBuyingListItemResponse> ongoing = service.getGroupBuyingFeed(GroupBuyingStatus.ONGOING, null, 100).getContent();

        assertThat(ended).extracting(GroupBuyingListItemResponse::getEndAt).isSortedAccordingTo(java.util.Comparator.reverseOrder());
        assertThat(ongoing).extracting(GroupBuyingListItemResponse::getStartAt).isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    @Test
    @DisplayName("size가 1~100이 아니면 INVALID_INPUT")
    void feed_invalidSize() {
        for (int size : new int[]{0, -1, 101}) {
            assertThatThrownBy(() -> service.getGroupBuyingFeed(null, null, size))
                    .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        }
    }

    @Test
    @DisplayName("잘못된 cursor는 500이 아니라 INVALID_INPUT")
    void feed_invalidCursor() {
        for (String cursor : new String[]{"", "abc", "!!!", "bm8tc2VwYXJhdG9y"}) {
            assertThatThrownBy(() -> service.getGroupBuyingFeed(null, cursor, 10))
                    .as("cursor [%s]", cursor)
                    .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        }
    }
}
