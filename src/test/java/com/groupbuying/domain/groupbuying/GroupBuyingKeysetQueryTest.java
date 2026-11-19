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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;

// 키셋(커서) 쿼리가 offset 방식과 같은 순서·같은 집합을 돌려주는지 전수 비교한다.
// 시작·종료 시각이 같은 항목(동점)과 경계(start == now, end == now)를 일부러 많이 만든다.
@SpringBootTest
@Transactional
class GroupBuyingKeysetQueryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 17, 12, 0, 0);
    private static final Sort START_ORDER = Sort.by(Sort.Order.desc("startAt"), Sort.Order.desc("gid"));
    private static final Sort END_ORDER = Sort.by(Sort.Order.desc("endAt"), Sort.Order.desc("gid"));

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

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder().email("k@abc.com").password("hashed").name("키셋").build());
        seller = sellerRepository.save(Seller.builder().businessNum("888-88-88888").storeName("상점").user(user).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        round = 0;
        seed();
    }

    private void seed() {
        LocalDateTime[] starts = {NOW.minusDays(3), NOW.minusDays(1), NOW.minusDays(1), NOW, NOW.plusDays(1), NOW.plusDays(1), NOW.plusDays(2)};
        LocalDateTime[] ends = {NOW.minusDays(2), NOW, NOW.plusDays(1), NOW.plusDays(1), NOW.plusDays(3)};
        int[] sold = {0, 50, 100};
        for (LocalDateTime start : starts) {
            for (LocalDateTime end : ends) {
                if (!start.isBefore(end)) continue;
                for (int qty : sold) {
                    for (int copy = 0; copy < 2; copy++) {     // 같은 (start, end)가 두 건: gid로만 구분되는 동점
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

    /** 한 상태의 목록을 키셋으로 n건씩 끝까지 읽는다. 첫 페이지는 기존 쿼리(정렬된 Pageable), 이후는 After 쿼리. */
    private List<Long> readByKeyset(Sort sort, boolean byEnd,
                                    BiFunction<Pageable, Void, List<Long>> first,
                                    CursorQuery after, int n) {
        List<Long> all = new ArrayList<>();
        List<Long> page = first.apply(PageRequest.of(0, n + 1, sort), null);
        int guard = 0;
        while (true) {
            // 커서가 앞으로 나아가지 않으면(조건 오류) 무한 반복 대신 실패로 끝낸다
            assertThat(++guard).as("커서가 전진하지 않음(같은 행을 계속 읽는 중)").isLessThan(1000);
            boolean hasNext = page.size() > n;
            List<Long> shown = hasNext ? page.subList(0, n) : page;
            all.addAll(shown);
            if (!hasNext) return all;
            GroupBuying last = repository.findById(shown.getLast()).orElseThrow();
            LocalDateTime cursorAt = byEnd ? last.getEndAt() : last.getStartAt();
            page = after.read(cursorAt, last.getGid(), PageRequest.of(0, n + 1));
        }
    }

    @FunctionalInterface
    private interface CursorQuery {
        List<Long> read(LocalDateTime cursorAt, Long cursorGid, Pageable pageable);
    }

    private void assertKeysetEqualsOffset(Sort sort, boolean byEnd, List<Long> expected,
                                          BiFunction<Pageable, Void, List<Long>> first, CursorQuery after) {
        assertThat(expected).isNotEmpty();
        for (int n : new int[]{1, 2, 3, 7, 1000}) {
            List<Long> got = readByKeyset(sort, byEnd, first, after, n);
            assertThat(got).as("페이지 크기 %d", n).doesNotHaveDuplicates().containsExactlyElementsOf(expected);
        }
    }

    @Test
    @DisplayName("전체(ALL): 키셋으로 이어 읽은 결과가 offset 한 번에 읽은 결과와 같은 순서·같은 집합이다")
    void all_keysetEqualsOffset() {
        List<Long> expected = repository.findAllGid(PageRequest.of(0, 10_000, START_ORDER));
        assertKeysetEqualsOffset(START_ORDER, false, expected,
                (p, v) -> repository.findAllGid(p),
                (at, gid, p) -> repository.findAllGidAfter(at, gid, p));
    }

    @Test
    @DisplayName("UPCOMING: 키셋 결과가 offset 결과와 같다")
    void upcoming_keysetEqualsOffset() {
        List<Long> expected = repository.findAllGidWithUpcoming(NOW, PageRequest.of(0, 10_000, START_ORDER));
        assertKeysetEqualsOffset(START_ORDER, false, expected,
                (p, v) -> repository.findAllGidWithUpcoming(NOW, p),
                (at, gid, p) -> repository.findAllGidWithUpcomingAfter(at, gid, NOW, p));
    }

    @Test
    @DisplayName("ONGOING: 키셋 결과가 offset 결과와 같다 (start == now 경계 포함)")
    void ongoing_keysetEqualsOffset() {
        List<Long> expected = repository.findAllGidWithOngoing(NOW, PageRequest.of(0, 10_000, START_ORDER));
        assertKeysetEqualsOffset(START_ORDER, false, expected,
                (p, v) -> repository.findAllGidWithOngoing(NOW, p),
                (at, gid, p) -> repository.findAllGidWithOngoingAfter(at, gid, NOW, p));
    }

    @Test
    @DisplayName("SOLD_OUT: 키셋 결과가 offset 결과와 같다")
    void soldOut_keysetEqualsOffset() {
        List<Long> expected = repository.findAllGidWithSoldOut(NOW, PageRequest.of(0, 10_000, START_ORDER));
        assertKeysetEqualsOffset(START_ORDER, false, expected,
                (p, v) -> repository.findAllGidWithSoldOut(NOW, p),
                (at, gid, p) -> repository.findAllGidWithSoldOutAfter(at, gid, NOW, p));
    }

    @Test
    @DisplayName("ENDED: endAt 기준 키셋 결과가 offset 결과와 같다 (end == now 경계 포함)")
    void ended_keysetEqualsOffset() {
        List<Long> expected = repository.findAllGidWithEnded(NOW, PageRequest.of(0, 10_000, END_ORDER));
        assertKeysetEqualsOffset(END_ORDER, true, expected,
                (p, v) -> repository.findAllGidWithEnded(NOW, p),
                (at, gid, p) -> repository.findAllGidWithEndedAfter(at, gid, NOW, p));
    }

    @Test
    @DisplayName("네 상태의 키셋 결과를 합치면 전체와 같고 서로 겹치지 않는다")
    void statuses_partitionAll() {
        int n = 5;
        List<Long> upcoming = readByKeyset(START_ORDER, false, (p, v) -> repository.findAllGidWithUpcoming(NOW, p),
                (at, gid, p) -> repository.findAllGidWithUpcomingAfter(at, gid, NOW, p), n);
        List<Long> ongoing = readByKeyset(START_ORDER, false, (p, v) -> repository.findAllGidWithOngoing(NOW, p),
                (at, gid, p) -> repository.findAllGidWithOngoingAfter(at, gid, NOW, p), n);
        List<Long> soldOut = readByKeyset(START_ORDER, false, (p, v) -> repository.findAllGidWithSoldOut(NOW, p),
                (at, gid, p) -> repository.findAllGidWithSoldOutAfter(at, gid, NOW, p), n);
        List<Long> ended = readByKeyset(END_ORDER, true, (p, v) -> repository.findAllGidWithEnded(NOW, p),
                (at, gid, p) -> repository.findAllGidWithEndedAfter(at, gid, NOW, p), n);
        List<Long> all = readByKeyset(START_ORDER, false, (p, v) -> repository.findAllGid(p),
                (at, gid, p) -> repository.findAllGidAfter(at, gid, p), n);

        List<Long> union = new ArrayList<>();
        union.addAll(upcoming); union.addAll(ongoing); union.addAll(soldOut); union.addAll(ended);
        assertThat(union).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(all);
    }
}
