package com.groupbuying.domain.groupbuying;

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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

// 목록 정렬 규칙: ENDED는 종료 일시(endAt) 내림차순(같으면 gid 내림차순), 나머지는 시작 일시(startAt) 내림차순.
// 테스트 DB에 다른 데이터가 있어도 영향받지 않게, 이 테스트가 만든 gid만 걸러 순서를 비교한다.
@SpringBootTest
@Transactional
class GroupBuyingListOrderTest {

    @Autowired
    private GroupBuyingService groupBuyingService;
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
    private final LocalDateTime now = LocalDateTime.now();

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder().email("o@abc.com").password("hashed").name("정렬").build());
        seller = sellerRepository.save(Seller.builder().businessNum("999-99-99999").storeName("상점").user(user).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        round = 0;
    }

    private Long save(LocalDateTime startAt, LocalDateTime endAt) {
        return groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(++round).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(startAt).endAt(endAt).build()).getGid();
    }

    private List<Long> listedGids(GroupBuyingStatus status, int page, int size, Set<Long> mine) {
        entityManager.flush();
        entityManager.clear();
        PageResponse<GroupBuyingListItemResponse> res = groupBuyingService.getGroupBuyings(status, page, size);
        return res.getContent().stream().map(GroupBuyingListItemResponse::getGid).filter(mine::contains).toList();
    }

    @Test
    @DisplayName("ENDED는 시작 일시가 아니라 종료 일시 내림차순이다 (두 순서가 다르게 되도록 만든 데이터)")
    void ended_isSortedByEndAtDesc_notStartAt() {
        // 시작 순서와 종료 순서가 서로 반대가 되도록 만든다
        Long early = save(now.minusDays(30), now.minusDays(3));   // 가장 먼저 시작, 가장 나중에 종료
        Long middle = save(now.minusDays(20), now.minusDays(5));
        Long late = save(now.minusDays(10), now.minusDays(8));    // 가장 늦게 시작, 가장 먼저 종료

        List<Long> ended = listedGids(GroupBuyingStatus.ENDED, 0, 100, Set.of(early, middle, late));

        assertThat(ended).containsExactly(early, middle, late);   // endAt 내림차순. startAt 내림차순이면 late, middle, early
    }

    @Test
    @DisplayName("종료 일시가 같으면 gid 내림차순이고, 페이지를 나눠도 중복·누락이 없다")
    void ended_tieBreaksByGidDesc_andPagesAreDisjoint() {
        LocalDateTime sameEnd = now.minusHours(1);
        List<Long> created = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            created.add(save(now.minusDays(2 + i), sameEnd));
        }
        Set<Long> mine = new HashSet<>(created);

        List<Long> all = listedGids(GroupBuyingStatus.ENDED, 0, 100, mine);
        List<Long> paged = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            paged.addAll(listedGids(GroupBuyingStatus.ENDED, page, 2, mine));
        }

        assertThat(all).containsExactlyElementsOf(created.reversed());   // gid 내림차순
        assertThat(paged).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(created);
    }

    @Test
    @DisplayName("ENDED가 아닌 목록은 그대로 시작 일시 내림차순이다 (진행 중, 전체)")
    void others_stillSortedByStartAtDesc() {
        Long oldest = save(now.minusDays(3), now.plusDays(5));
        Long newest = save(now.minusHours(1), now.plusDays(1));
        Long middle = save(now.minusDays(1), now.plusDays(2));
        Set<Long> mine = Set.of(oldest, newest, middle);

        assertThat(listedGids(GroupBuyingStatus.ONGOING, 0, 100, mine)).containsExactly(newest, middle, oldest);
        assertThat(listedGids(null, 0, 100, mine)).containsExactly(newest, middle, oldest);
    }

    @Test
    @DisplayName("ENDED 정렬용 인덱스는 end_at 열이다")
    void endedIndex_isOnEndAt() {
        Object columns = entityManager.createNativeQuery(
                "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics "
                        + "WHERE table_schema = DATABASE() AND table_name = 'group_buying' AND index_name = 'idx_group_buying_end'")
                .getSingleResult();

        assertThat(columns).isEqualTo("end_at");
    }
}
