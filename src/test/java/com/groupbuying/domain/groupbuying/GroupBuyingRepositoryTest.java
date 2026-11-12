package com.groupbuying.domain.groupbuying;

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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// 시각(now)을 직접 고정해서 상태별 조회 조건의 경계값과 "겹치지 않고 합치면 전체"를 검증한다.
@SpringBootTest
@Transactional
class GroupBuyingRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 21, 12, 0, 0);
    private static final Pageable PAGE = PageRequest.of(0, 100, Sort.by("startAt").descending());

    @Autowired
    private GroupBuyingRepository groupBuyingRepository;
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

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder().email("a@abc.com").password("hashed").name("테스트").build());
        seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(user).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        round = 0;
    }

    private Long save(int qtySold, LocalDateTime startAt, LocalDateTime endAt) {
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(++round).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(startAt).endAt(endAt).build());
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        return groupBuying.getGid();
    }

    private List<Long> ids(Page<Long> page) {
        return page.getContent();
    }

    @Test
    @DisplayName("경계: 시작 정각은 ONGOING(UPCOMING 아님), 마감 정각은 ENDED(ONGOING 아님)")
    void boundaries_startInclusive_endExclusive() {
        Long startsNow = save(0, NOW, NOW.plusHours(1));                       // 시작 정각 → ONGOING
        Long startsLater = save(0, NOW.plusSeconds(1), NOW.plusHours(1));      // 1초 뒤 시작 → UPCOMING
        Long endsNow = save(0, NOW.minusHours(1), NOW);                        // 마감 정각 → ENDED
        Long endsLater = save(0, NOW.minusHours(1), NOW.plusSeconds(1));       // 1초 뒤 마감 → ONGOING

        assertThat(ids(groupBuyingRepository.findAllGidWithOngoing(NOW, PAGE))).containsExactlyInAnyOrder(startsNow, endsLater);
        assertThat(ids(groupBuyingRepository.findAllGidWithUpcoming(NOW, PAGE))).containsExactly(startsLater);
        assertThat(ids(groupBuyingRepository.findAllGidWithEnded(NOW, PAGE))).containsExactly(endsNow);
    }

    @Test
    @DisplayName("경계: 품절 + 마감 정각은 ENDED, 마감 전 품절은 SOLD_OUT")
    void boundaries_soldOutVsEnded() {
        Long soldOutBeforeEnd = save(100, NOW.minusHours(1), NOW.plusSeconds(1));
        Long soldOutAtEnd = save(100, NOW.minusHours(1), NOW);

        assertThat(ids(groupBuyingRepository.findAllGidWithSoldOut(NOW, PAGE))).containsExactly(soldOutBeforeEnd);
        assertThat(ids(groupBuyingRepository.findAllGidWithEnded(NOW, PAGE))).containsExactly(soldOutAtEnd);
    }

    @Test
    @DisplayName("재고 경계: 99/100 판매는 ONGOING, 100/100은 SOLD_OUT")
    void boundaries_stock() {
        Long almost = save(99, NOW.minusHours(1), NOW.plusHours(1));
        Long full = save(100, NOW.minusHours(1), NOW.plusHours(1));

        assertThat(ids(groupBuyingRepository.findAllGidWithOngoing(NOW, PAGE))).containsExactly(almost);
        assertThat(ids(groupBuyingRepository.findAllGidWithSoldOut(NOW, PAGE))).containsExactly(full);
    }

    @Test
    @DisplayName("네 상태 조회는 서로 겹치지 않고, 합치면 전체와 같다 (시각·재고 조합 전수)")
    void statusQueries_partitionAll() {
        LocalDateTime[] starts = {NOW.minusDays(2), NOW.minusSeconds(1), NOW, NOW.plusSeconds(1), NOW.plusDays(2)};
        LocalDateTime[] ends = {NOW.minusDays(1), NOW.minusSeconds(1), NOW, NOW.plusSeconds(1), NOW.plusDays(3)};
        int[] sold = {0, 99, 100};
        for (LocalDateTime start : starts) {
            for (LocalDateTime end : ends) {
                if (!start.isBefore(end)) continue;     // startAt < endAt인 유효한 조합만
                for (int qty : sold) {
                    save(qty, start, end);
                }
            }
        }

        List<Long> all = ids(groupBuyingRepository.findAllGid(PAGE));
        List<Long> upcoming = ids(groupBuyingRepository.findAllGidWithUpcoming(NOW, PAGE));
        List<Long> ongoing = ids(groupBuyingRepository.findAllGidWithOngoing(NOW, PAGE));
        List<Long> soldOut = ids(groupBuyingRepository.findAllGidWithSoldOut(NOW, PAGE));
        List<Long> ended = ids(groupBuyingRepository.findAllGidWithEnded(NOW, PAGE));

        List<Long> union = new java.util.ArrayList<>();
        union.addAll(upcoming);
        union.addAll(ongoing);
        union.addAll(soldOut);
        union.addAll(ended);
        assertThat(union).as("겹침 없이(중복 없음) 합치면 전체").doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(all);
    }

    @Test
    @DisplayName("쿼리의 상태 분류는 엔티티의 유효 상태 계산과 모든 조합에서 일치한다")
    void statusQueries_agreeWithEntityStatus() {
        LocalDateTime[] starts = {NOW.minusDays(2), NOW, NOW.plusSeconds(1), NOW.plusDays(2)};
        LocalDateTime[] ends = {NOW.minusSeconds(1), NOW, NOW.plusSeconds(1), NOW.plusDays(3)};
        int[] sold = {0, 100};
        for (LocalDateTime start : starts) {
            for (LocalDateTime end : ends) {
                if (!start.isBefore(end)) continue;
                for (int qty : sold) {
                    save(qty, start, end);
                }
            }
        }

        for (GroupBuyingStatus status : GroupBuyingStatus.values()) {
            Page<Long> page = switch (status) {
                case UPCOMING -> groupBuyingRepository.findAllGidWithUpcoming(NOW, PAGE);
                case ONGOING -> groupBuyingRepository.findAllGidWithOngoing(NOW, PAGE);
                case SOLD_OUT -> groupBuyingRepository.findAllGidWithSoldOut(NOW, PAGE);
                case ENDED -> groupBuyingRepository.findAllGidWithEnded(NOW, PAGE);
            };
            for (Long gid : page.getContent()) {
                GroupBuying groupBuying = groupBuyingRepository.findById(gid).orElseThrow();
                assertThat(groupBuying.checkValidGroupBuyingStatus(NOW))
                        .as("쿼리가 %s로 분류한 건은 엔티티 계산도 %s여야 한다", status, status).isEqualTo(status);
            }
        }
    }

    // 재고 증감 쿼리는 영속성 컨텍스트를 거치지 않고 DB를 직접 바꾸므로, 읽기 전에 flush/clear로 DB 값을 다시 읽는다.
    private int qtySoldOf(Long gid) {
        entityManager.flush();
        entityManager.clear();
        return groupBuyingRepository.findById(gid).orElseThrow().getQtySold();
    }

    private Long savedWithSold(int qtyLimited, int qtySold) {
        GroupBuying groupBuying = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(++round).qtyLimited(qtyLimited).priceGroupbuying(99000).discountRate(34.0)
                .startAt(NOW.minusHours(1)).endAt(NOW.plusHours(1)).build());
        ReflectionTestUtils.setField(groupBuying, "qtySold", qtySold);
        entityManager.flush();
        return groupBuying.getGid();
    }

    @Test
    @DisplayName("재고 차감 쿼리: 수량만큼 qtySold가 늘고 1행을 갱신한다")
    void reserveStockIfAvailable_increasesQtySold() {
        Long gid = savedWithSold(100, 45);

        int rows = groupBuyingRepository.reserveStockIfAvailable(gid, 3);

        assertThat(rows).isEqualTo(1);
        assertThat(qtySoldOf(gid)).isEqualTo(48);
    }

    @Test
    @DisplayName("재고 차감 쿼리 경계: 남은 수량과 같으면 성공해 qtySold가 qtyLimited가 되고, 남은 수량을 1이라도 넘으면 0행이고 값은 그대로다")
    void reserveStockIfAvailable_boundary() {
        Long exactly = savedWithSold(100, 99);
        Long over = savedWithSold(100, 99);
        Long soldOut = savedWithSold(100, 100);

        assertThat(groupBuyingRepository.reserveStockIfAvailable(exactly, 1)).isEqualTo(1);
        assertThat(groupBuyingRepository.reserveStockIfAvailable(over, 2)).isZero();
        assertThat(groupBuyingRepository.reserveStockIfAvailable(soldOut, 1)).isZero();

        assertThat(qtySoldOf(exactly)).isEqualTo(100);
        assertThat(qtySoldOf(over)).isEqualTo(99);
        assertThat(qtySoldOf(soldOut)).isEqualTo(100);
    }

    @Test
    @DisplayName("재고 차감 쿼리: 없는 gid는 0행")
    void reserveStockIfAvailable_unknownGid_returnsZero() {
        assertThat(groupBuyingRepository.reserveStockIfAvailable(987654321L, 1)).isZero();
    }

    @Test
    @DisplayName("재고 복구 쿼리: 수량만큼 qtySold가 줄고 1행을 갱신한다")
    void releaseStockIfPossible_decreasesQtySold() {
        Long gid = savedWithSold(100, 45);

        int rows = groupBuyingRepository.releaseStockIfPossible(gid, 3);

        assertThat(rows).isEqualTo(1);
        assertThat(qtySoldOf(gid)).isEqualTo(42);
    }

    @Test
    @DisplayName("재고 복구 쿼리 경계: 판매 수량과 같으면 0까지 복구하고, 판매 수량보다 많으면 0행이고 값은 그대로다(음수 방지)")
    void releaseStockIfPossible_boundary() {
        Long exactly = savedWithSold(100, 1);
        Long over = savedWithSold(100, 1);
        Long none = savedWithSold(100, 0);

        assertThat(groupBuyingRepository.releaseStockIfPossible(exactly, 1)).isEqualTo(1);
        assertThat(groupBuyingRepository.releaseStockIfPossible(over, 2)).isZero();
        assertThat(groupBuyingRepository.releaseStockIfPossible(none, 1)).isZero();

        assertThat(qtySoldOf(exactly)).isZero();
        assertThat(qtySoldOf(over)).isEqualTo(1);
        assertThat(qtySoldOf(none)).isZero();
    }

    @Test
    @DisplayName("재고 복구 쿼리: 없는 gid는 0행")
    void releaseStockIfPossible_unknownGid_returnsZero() {
        assertThat(groupBuyingRepository.releaseStockIfPossible(987654321L, 1)).isZero();
    }

    @Test
    @DisplayName("차감과 복구는 서로를 되돌린다 (qtySold가 원래 값으로 돌아온다)")
    void reserveThenRelease_returnsToOriginal() {
        Long gid = savedWithSold(100, 10);

        groupBuyingRepository.reserveStockIfAvailable(gid, 5);
        groupBuyingRepository.releaseStockIfPossible(gid, 5);

        assertThat(qtySoldOf(gid)).isEqualTo(10);
    }

    // ---- 두 단계 조회(1단계: id만 페이지로, 2단계: id 목록으로 join fetch) ----

    @Test
    @DisplayName("1단계: id 목록은 startAt 내림차순이고 페이지 크기·건수(totalElements)가 정확하다")
    void gidPage_sortedByStartAtDesc_withTotalElements() {
        Long oldest = save(0, NOW.minusDays(3), NOW.plusDays(1));
        Long newest = save(0, NOW.minusHours(1), NOW.plusDays(1));
        Long middle = save(0, NOW.minusDays(1), NOW.plusDays(1));

        Page<Long> first = groupBuyingRepository.findAllGid(PageRequest.of(0, 2, Sort.by("startAt").descending()));
        Page<Long> second = groupBuyingRepository.findAllGid(PageRequest.of(1, 2, Sort.by("startAt").descending()));

        assertThat(first.getContent()).containsExactly(newest, middle);
        assertThat(second.getContent()).containsExactly(oldest);
        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
    }

    @Test
    @DisplayName("1단계: 범위를 넘은 페이지는 빈 id 목록이고 건수는 그대로다")
    void gidPage_beyondLast_isEmptyWithTotal() {
        save(0, NOW.minusDays(1), NOW.plusDays(1));

        Page<Long> page = groupBuyingRepository.findAllGid(PageRequest.of(5, 20, Sort.by("startAt").descending()));

        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isEqualTo(1);
    }

    @Test
    @DisplayName("1단계 상태 조회의 건수(totalElements)는 해당 상태의 전체 건수와 같다")
    void gidPage_totalElements_matchesStatusCount() {
        save(0, NOW.minusDays(1), NOW.plusDays(1));       // ONGOING
        save(0, NOW.minusDays(1), NOW.plusDays(1));       // ONGOING
        save(100, NOW.minusDays(1), NOW.plusDays(1));     // SOLD_OUT
        save(0, NOW.minusDays(3), NOW.minusDays(2));      // ENDED

        assertThat(groupBuyingRepository.findAllGidWithOngoing(NOW, PAGE).getTotalElements()).isEqualTo(2);
        assertThat(groupBuyingRepository.findAllGidWithSoldOut(NOW, PAGE).getTotalElements()).isEqualTo(1);
        assertThat(groupBuyingRepository.findAllGidWithEnded(NOW, PAGE).getTotalElements()).isEqualTo(1);
        assertThat(groupBuyingRepository.findAllGidWithUpcoming(NOW, PAGE).getTotalElements()).isZero();
    }

    @Test
    @DisplayName("2단계: id 목록의 엔티티를 상품·판매자와 함께 읽고, 결과 순서는 id 순서와 무관하다(순서 복원은 서비스의 몫)")
    void byGidIn_returnsEntitiesWithAssociations_inUnspecifiedOrder() {
        Long a = save(0, NOW.minusDays(3), NOW.plusDays(1));
        Long b = save(0, NOW.minusDays(1), NOW.plusDays(1));
        Long c = save(0, NOW.minusHours(1), NOW.plusDays(1));
        entityManager.flush();
        entityManager.clear();

        List<GroupBuying> found = groupBuyingRepository.findAllWithProductAndSellerByGidIn(List.of(c, a));

        assertThat(found).extracting(GroupBuying::getGid).containsExactlyInAnyOrder(a, c).doesNotContain(b);
        assertThat(entityManager.getEntityManagerFactory().getPersistenceUnitUtil().isLoaded(found.get(0), "product")).isTrue();
        assertThat(entityManager.getEntityManagerFactory().getPersistenceUnitUtil().isLoaded(found.get(0), "seller")).isTrue();
    }

    @Test
    @DisplayName("2단계: 빈 id 목록으로 조회해도 오류 없이 빈 결과다")
    void byGidIn_emptyList_returnsEmpty() {
        assertThat(groupBuyingRepository.findAllWithProductAndSellerByGidIn(List.of())).isEmpty();
    }

    @Test
    @DisplayName("V4: 목록용 덮는 인덱스가 (start_at, end_at, qty_sold, qty_limited) 순서로 존재한다 (지연 조인이 인덱스로 id만 읽기 위한 조건)")
    void listIndex_existsWithExpectedColumnOrder() {
        @SuppressWarnings("unchecked")
        List<String> columns = entityManager.createNativeQuery("""
                SELECT column_name FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'group_buying' AND index_name = 'idx_group_buying_list'
                ORDER BY seq_in_index
                """).getResultList();

        assertThat(columns).containsExactly("start_at", "end_at", "qty_sold", "qty_limited");
    }
}
