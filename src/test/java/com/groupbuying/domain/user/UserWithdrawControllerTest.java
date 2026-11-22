package com.groupbuying.domain.user;

import com.groupbuying.domain.address.Address;
import com.groupbuying.domain.address.AddressRepository;
import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.order.OrderStatus;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.global.security.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 회원 탈퇴(DELETE /api/v1/users/me, 명세 §2.6): 200과 익명화·배송지 삭제, 진행 중 주문·공동구매면 409, 이미 탈퇴했으면 401.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserWithdrawControllerTest {

    private static final String URL = "/api/v1/users/me";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private AddressRepository addressRepository;
    @Autowired private SellerRepository sellerRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private GroupBuyingRepository groupBuyingRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private EntityManager entityManager;

    private User owner;          // 판매자(공동구매 개설자)
    private Seller seller;
    private Product product;
    private int round;

    @BeforeEach
    void setUp() {
        owner = saveUser("owner@abc.com");
        seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(owner).build());
        product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        round = 0;
    }

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("홍길동").build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), user.getRole());
    }

    private GroupBuying groupBuyingEndingAt(LocalDateTime endAt) {
        return groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(++round)
                .qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(LocalDateTime.now().minusDays(10)).endAt(endAt).build());
    }

    private Order saveOrder(User user, OrderStatus status) {
        GroupBuying gb = groupBuyingEndingAt(LocalDateTime.now().plusDays(1));
        Order order = orderRepository.save(Order.builder().user(user).groupBuying(gb).deliveryAddress("서울")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now()).build());
        ReflectionTestUtils.setField(order, "orderStatus", status);
        return order;
    }

    private void saveAddress(User user, String address) {
        addressRepository.save(Address.builder().address(address).user(user).build());
    }

    private ResultActions withdraw(String authorization) throws Exception {
        var request = delete(URL);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    private User reload(User user) {
        entityManager.flush();
        entityManager.clear();
        return userRepository.findById(user.getUid()).orElseThrow();
    }

    @Test
    @DisplayName("탈퇴하면 200과 withdrawnAt을 돌려주고, 익명화되고 배송지가 모두 삭제된다")
    void withdraw_success_anonymizesAndDeletesAddresses() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        saveAddress(buyer, "서울 1");
        saveAddress(buyer, "서울 2");

        withdraw(bearer(buyer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.withdrawnAt").isString())
                .andExpect(jsonPath("$.error").doesNotExist());

        User found = reload(buyer);
        assertThat(found.isWithdrawn()).isTrue();
        assertThat(found.getEmail()).isEqualTo("deleted-" + buyer.getUid() + "@deleted.invalid");
        assertThat(found.getName()).isEqualTo("탈퇴한 회원");
        assertThat(found.getPassword()).isNotEqualTo("hashed");
        assertThat(addressRepository.findAllByUserUidOrderByAddressNumAsc(buyer.getUid())).isEmpty();
    }

    @Test
    @DisplayName("다른 사용자의 배송지와 계정은 건드리지 않는다")
    void withdraw_doesNotTouchOtherUsers() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        User other = saveUser("other@abc.com");
        saveAddress(buyer, "서울 1");
        saveAddress(other, "부산 1");

        withdraw(bearer(buyer)).andExpect(status().isOk());

        assertThat(addressRepository.findAllByUserUidOrderByAddressNumAsc(other.getUid())).hasSize(1);
        assertThat(reload(other).isWithdrawn()).isFalse();
    }

    @Test
    @DisplayName("결제 전(ORDER_CREATED) 주문이 있으면 409 HAS_ACTIVE_ORDER이고 아무것도 바뀌지 않는다")
    void withdraw_withOrderCreated_conflict() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        saveAddress(buyer, "서울 1");
        saveOrder(buyer, OrderStatus.ORDER_CREATED);

        withdraw(bearer(buyer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("HAS_ACTIVE_ORDER"));

        assertThat(reload(buyer).isWithdrawn()).isFalse();
        assertThat(addressRepository.findAllByUserUidOrderByAddressNumAsc(buyer.getUid())).hasSize(1);
    }

    @Test
    @DisplayName("결제 완료(PAYMENT_COMPLETED) 주문이 있어도 409 HAS_ACTIVE_ORDER다")
    void withdraw_withPaymentCompleted_conflict() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        saveOrder(buyer, OrderStatus.PAYMENT_COMPLETED);

        withdraw(bearer(buyer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("HAS_ACTIVE_ORDER"));
    }

    @Test
    @DisplayName("취소된 주문만 있으면 탈퇴할 수 있다")
    void withdraw_withOnlyCancelledOrder_ok() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        saveOrder(buyer, OrderStatus.CANCELLED);

        withdraw(bearer(buyer)).andExpect(status().isOk());

        assertThat(reload(buyer).isWithdrawn()).isTrue();
    }

    @Test
    @DisplayName("판매자의 공동구매가 아직 끝나지 않았으면(endAt이 미래) 409 HAS_ACTIVE_GROUPBUYING이다")
    void withdraw_sellerWithActiveGroupBuying_conflict() throws Exception {
        groupBuyingEndingAt(LocalDateTime.now().plusHours(1));

        withdraw(bearer(owner))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("HAS_ACTIVE_GROUPBUYING"));

        assertThat(reload(owner).isWithdrawn()).isFalse();
    }

    @Test
    @DisplayName("판매자의 공동구매가 모두 종료됐으면 탈퇴할 수 있다")
    void withdraw_sellerWithOnlyEndedGroupBuying_ok() throws Exception {
        groupBuyingEndingAt(LocalDateTime.now().minusHours(1));

        withdraw(bearer(owner)).andExpect(status().isOk());

        assertThat(reload(owner).isWithdrawn()).isTrue();
    }

    @Test
    @DisplayName("이미 탈퇴한 사용자가 같은 토큰으로 다시 요청하면 500이 아니라 401이다")
    void withdraw_twice_unauthorized() throws Exception {
        User buyer = saveUser("buyer@abc.com");
        String token = bearer(buyer);

        withdraw(token).andExpect(status().isOk());
        withdraw(token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("토큰이 없으면 401이다")
    void withdraw_withoutToken_unauthorized() throws Exception {
        withdraw(null).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("탈퇴한 이메일로 다시 가입할 수 있다")
    void withdraw_thenSameEmailCanRegisterAgain() throws Exception {
        User buyer = saveUser("same@abc.com");

        withdraw(bearer(buyer)).andExpect(status().isOk());
        entityManager.flush();

        assertThat(userRepository.existsByEmail("same@abc.com")).isFalse();
        User again = saveUser("same@abc.com");
        assertThat(again.getUid()).isNotEqualTo(buyer.getUid());
    }
}
