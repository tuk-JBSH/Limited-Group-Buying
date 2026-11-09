package com.groupbuying.domain.groupbuying;

import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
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

    private List<Long> ids(Page<GroupBuying> page) {
        return page.getContent().stream().map(GroupBuying::getGid).toList();
    }

    @Test
    @DisplayName("경계: 시작 정각은 ONGOING(UPCOMING 아님), 마감 정각은 ENDED(ONGOING 아님)")
    void boundaries_startInclusive_endExclusive() {
        Long startsNow = save(0, NOW, NOW.plusHours(1));                       // 시작 정각 → ONGOING
        Long startsLater = save(0, NOW.plusSeconds(1), NOW.plusHours(1));      // 1초 뒤 시작 → UPCOMING
        Long endsNow = save(0, NOW.minusHours(1), NOW);                        // 마감 정각 → ENDED
        Long endsLater = save(0, NOW.minusHours(1), NOW.plusSeconds(1));       // 1초 뒤 마감 → ONGOING

        assertThat(ids(groupBuyingRepository.findAllWithOngoing(NOW, PAGE))).containsExactlyInAnyOrder(startsNow, endsLater);
        assertThat(ids(groupBuyingRepository.findAllWithUpcoming(NOW, PAGE))).containsExactly(startsLater);
        assertThat(ids(groupBuyingRepository.findAllWithEnded(NOW, PAGE))).containsExactly(endsNow);
    }

    @Test
    @DisplayName("경계: 품절 + 마감 정각은 ENDED, 마감 전 품절은 SOLD_OUT")
    void boundaries_soldOutVsEnded() {
        Long soldOutBeforeEnd = save(100, NOW.minusHours(1), NOW.plusSeconds(1));
        Long soldOutAtEnd = save(100, NOW.minusHours(1), NOW);

        assertThat(ids(groupBuyingRepository.findAllWithSoldOut(NOW, PAGE))).containsExactly(soldOutBeforeEnd);
        assertThat(ids(groupBuyingRepository.findAllWithEnded(NOW, PAGE))).containsExactly(soldOutAtEnd);
    }

    @Test
    @DisplayName("재고 경계: 99/100 판매는 ONGOING, 100/100은 SOLD_OUT")
    void boundaries_stock() {
        Long almost = save(99, NOW.minusHours(1), NOW.plusHours(1));
        Long full = save(100, NOW.minusHours(1), NOW.plusHours(1));

        assertThat(ids(groupBuyingRepository.findAllWithOngoing(NOW, PAGE))).containsExactly(almost);
        assertThat(ids(groupBuyingRepository.findAllWithSoldOut(NOW, PAGE))).containsExactly(full);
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

        List<Long> all = ids(groupBuyingRepository.findAllWithProductAndSeller(PAGE));
        List<Long> upcoming = ids(groupBuyingRepository.findAllWithUpcoming(NOW, PAGE));
        List<Long> ongoing = ids(groupBuyingRepository.findAllWithOngoing(NOW, PAGE));
        List<Long> soldOut = ids(groupBuyingRepository.findAllWithSoldOut(NOW, PAGE));
        List<Long> ended = ids(groupBuyingRepository.findAllWithEnded(NOW, PAGE));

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
            Page<GroupBuying> page = switch (status) {
                case UPCOMING -> groupBuyingRepository.findAllWithUpcoming(NOW, PAGE);
                case ONGOING -> groupBuyingRepository.findAllWithOngoing(NOW, PAGE);
                case SOLD_OUT -> groupBuyingRepository.findAllWithSoldOut(NOW, PAGE);
                case ENDED -> groupBuyingRepository.findAllWithEnded(NOW, PAGE);
            };
            for (GroupBuying groupBuying : page.getContent()) {
                assertThat(groupBuying.checkValidGroupBuyingStatus(NOW))
                        .as("쿼리가 %s로 분류한 건은 엔티티 계산도 %s여야 한다", status, status).isEqualTo(status);
            }
        }
    }

    @Test
    @DisplayName("비관적 락 조회: gid로 찾고 엔티티에 PESSIMISTIC_WRITE 락이 걸린다(일반 findById는 락 없음)")
    void findByIdOnPessimisticLock_locksEntity() {
        Long lockedId = save(0, NOW, NOW.plusHours(1));
        Long plainId = save(0, NOW, NOW.plusHours(1));
        entityManager.flush();
        entityManager.clear();

        GroupBuying locked = groupBuyingRepository.findByIdOnPessimisticLock(lockedId).orElseThrow();
        GroupBuying plain = groupBuyingRepository.findById(plainId).orElseThrow();

        assertThat(locked.getGid()).isEqualTo(lockedId);
        assertThat(entityManager.getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(entityManager.getLockMode(plain)).isEqualTo(LockModeType.NONE);
    }

    @Test
    @DisplayName("비관적 락 조회: 없는 gid는 빈 Optional")
    void findByIdOnPessimisticLock_notFound_returnsEmpty() {
        assertThat(groupBuyingRepository.findByIdOnPessimisticLock(987654321L)).isEmpty();
    }
}
