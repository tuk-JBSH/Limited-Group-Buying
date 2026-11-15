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
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

// 목록 건수(totalElements) 로컬 TTL 캐시를 실제 MySQL로 검증한다. 테스트 기본 설정은 TTL 0이라 여기서만 TTL을 켠다.
// 서비스가 트랜잭션을 직접 여닫으므로 @Transactional을 붙이지 않고, 만든 데이터는 직접 지운다.
@SpringBootTest
@TestPropertySource(properties = "groupbuying.list.count-ttl-ms=600000")
class GroupBuyingListCountCacheIntegrationTest {

    @Autowired
    private GroupBuyingService groupBuyingService;
    @Autowired
    private GroupBuyingCountCache countCache;
    @Autowired
    private GroupBuyingRepository groupBuyingRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private SellerRepository sellerRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private User sellerUser;
    private Seller seller;
    private Product product;
    private int round;
    private final List<Long> gids = new ArrayList<>();

    @BeforeEach
    void setUp() {
        // 스프링 컨텍스트가 테스트 메서드 사이에 공유되므로 캐시를 비워 서로 영향을 주지 않게 한다
        ((ConcurrentHashMap<?, ?>) ReflectionTestUtils.getField(countCache, "cache")).clear();

        String key = UUID.randomUUID().toString().substring(0, 8);
        sellerUser = userRepository.save(User.builder().email("s-" + key + "@abc.com").password("hashed").name("판매자").build());
        seller = sellerRepository.save(Seller.builder().businessNum("BN-" + key).storeName("상점").user(sellerUser).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
    }

    @AfterEach
    void tearDown() {
        groupBuyingRepository.deleteAllById(gids);
        productRepository.deleteById(product.getPid());
        sellerRepository.deleteById(seller.getSid());
        userRepository.deleteById(sellerUser.getUid());
    }

    /** 이미 끝난 공동구매를 만든다. startAt이 클수록 목록 앞쪽에 온다. */
    private Long savedEnded(LocalDateTime startAt) {
        GroupBuying gb = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product)
                .round(++round).qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(startAt).endAt(startAt.plusHours(1)).build());
        gids.add(gb.getGid());
        return gb.getGid();
    }

    private Statistics statistics() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        return statistics;
    }

    private long statementsOf(Runnable call) {
        Statistics statistics = statistics();
        statistics.clear();
        call.run();
        long count = statistics.getPrepareStatementCount();
        statistics.setStatisticsEnabled(false);
        return count;
    }

    @Test
    @DisplayName("첫 요청의 totalElements는 정확하고, TTL 안의 두 번째 요청은 건수 쿼리 1개만큼 SQL이 줄어든다")
    void secondRequestSkipsCountQuery() {
        savedEnded(LocalDateTime.now().minusDays(3));
        savedEnded(LocalDateTime.now().minusDays(2));

        PageResponse<GroupBuyingListItemResponse>[] first = new PageResponse[1];
        long firstStatements = statementsOf(() -> first[0] = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 0, 20));
        PageResponse<GroupBuyingListItemResponse>[] second = new PageResponse[1];
        long secondStatements = statementsOf(() -> second[0] = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 0, 20));

        assertThat(first[0].getTotalElements()).isEqualTo(groupBuyingRepository.findAllGidWithEndedCount(LocalDateTime.now()));
        assertThat(second[0].getTotalElements()).isEqualTo(first[0].getTotalElements());
        assertThat(firstStatements - secondStatements).isEqualTo(1);
    }

    @Test
    @DisplayName("TTL 안에서는 새 공동구매가 목록(content)에는 바로 보이지만, 꽉 찬 페이지의 totalElements는 이전 값이다")
    void listIsFresh_countIsStaleWithinTtl() {
        savedEnded(LocalDateTime.now().minusDays(3));
        long before = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 0, 1).getTotalElements();

        Long added = savedEnded(LocalDateTime.now().minusDays(1));   // 가장 최근 시작이라 목록 맨 앞
        PageResponse<GroupBuyingListItemResponse> after = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 0, 1);

        assertThat(after.getContent().get(0).getGid()).isEqualTo(added);
        assertThat(after.getTotalElements()).isEqualTo(before);   // 캐시된 이전 건수(페이지가 꽉 차서 보정되지 않음)
    }

    @Test
    @DisplayName("덜 찬 마지막 페이지에서 목록이 캐시 건수보다 많으면 PageImpl이 건수를 offset+content 크기로 올려 잡는다")
    void partialLastPage_correctsStaleCountUpward() {
        savedEnded(LocalDateTime.now().minusDays(3));
        long before = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 0, 100).getTotalElements();
        savedEnded(LocalDateTime.now().minusDays(1));

        PageResponse<GroupBuyingListItemResponse> after = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 0, 100);

        assertThat(after.getContent()).hasSize((int) before + 1);
        assertThat(after.getTotalElements()).isEqualTo(before + 1);
        assertThat(after.isLast()).isTrue();
    }

    @Test
    @DisplayName("캐시가 비워진(만료된) 뒤에는 새 건수가 반영된다")
    void afterCacheCleared_countIsRefreshed() {
        savedEnded(LocalDateTime.now().minusDays(3));
        long before = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 0, 100).getTotalElements();
        savedEnded(LocalDateTime.now().minusDays(1));

        ((ConcurrentHashMap<?, ?>) ReflectionTestUtils.getField(countCache, "cache")).clear();
        long after = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 0, 100).getTotalElements();

        assertThat(after).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("범위를 넘은 페이지는 빈 목록이고 totalElements는 캐시된 전체 건수다")
    void beyondLastPage_keepsTotal() {
        savedEnded(LocalDateTime.now().minusDays(1));

        PageResponse<GroupBuyingListItemResponse> res = groupBuyingService.getGroupBuyings(GroupBuyingStatus.ENDED, 50, 20);

        assertThat(res.getContent()).isEmpty();
        assertThat(res.getTotalElements()).isGreaterThanOrEqualTo(1);
    }
}
