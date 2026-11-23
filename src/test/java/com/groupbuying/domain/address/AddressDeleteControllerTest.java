package com.groupbuying.domain.address;

import com.groupbuying.domain.groupbuying.GroupBuying;
import com.groupbuying.domain.groupbuying.GroupBuyingRepository;
import com.groupbuying.domain.order.Order;
import com.groupbuying.domain.order.OrderRepository;
import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import com.groupbuying.domain.product.ProductRepository;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.Role;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import com.groupbuying.global.security.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 배송지 삭제(DELETE /api/v1/users/addresses/{addressNum}, 명세 §2.7):
// 본인 것만 삭제, 남의 것·없는 번호는 구분 없이 404, 한 번만 성공, 주문의 deliveryAddress 문자열은 영향 없음.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AddressDeleteControllerTest {

    private static final String URL = "/api/v1/users/addresses/";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private AddressRepository addressRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private EntityManager entityManager;
    @Autowired private SellerRepository sellerRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private GroupBuyingRepository groupBuyingRepository;
    @Autowired private OrderRepository orderRepository;

    private User saveUser(String email) {
        return userRepository.save(User.builder().email(email).password("hashed").name("테스트").build());
    }

    private Address saveAddress(User user, String address) {
        return addressRepository.save(Address.builder().address(address).user(user).build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.createToken(user.getUid(), Role.USER);
    }

    private ResultActions deleteAddress(String authorization, String pathValue) throws Exception {
        var request = delete(URL + pathValue);
        if (authorization != null) {
            request = request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    private boolean exists(Long addressNum) {
        entityManager.flush();
        entityManager.clear();
        return addressRepository.findById(addressNum).isPresent();
    }

    @Test
    @DisplayName("본인 배송지를 삭제하면 200과 삭제된 배송지를 돌려주고 DB에서 사라진다")
    void delete_own_ok() throws Exception {
        User user = saveUser("a@abc.com");
        Address address = saveAddress(user, "서울특별시 강남구 테헤란로 123 4층");

        deleteAddress(bearer(user), String.valueOf(address.getAddressNum()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.addressNum").value(address.getAddressNum()))
                .andExpect(jsonPath("$.data.address").value("서울특별시 강남구 테헤란로 123 4층"))
                .andExpect(jsonPath("$.error").doesNotExist());

        assertThat(exists(address.getAddressNum())).isFalse();
    }

    @Test
    @DisplayName("같은 배송지를 다시 삭제하면 404 RESOURCE_NOT_FOUND다")
    void delete_twice_notFound() throws Exception {
        User user = saveUser("a@abc.com");
        Address address = saveAddress(user, "서울");
        String token = bearer(user);

        deleteAddress(token, String.valueOf(address.getAddressNum())).andExpect(status().isOk());
        deleteAddress(token, String.valueOf(address.getAddressNum()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("다른 사용자의 배송지는 403이 아니라 404이고, 삭제되지 않고 그대로 남는다")
    void delete_othersAddress_notFoundAndKept() throws Exception {
        User owner = saveUser("owner@abc.com");
        User other = saveUser("other@abc.com");
        Address address = saveAddress(owner, "서울");

        deleteAddress(bearer(other), String.valueOf(address.getAddressNum()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));

        assertThat(exists(address.getAddressNum())).isTrue();
    }

    @Test
    @DisplayName("존재하지 않는 번호도 404이고, 남의 것과 응답이 같다(존재 여부를 알려 주지 않음)")
    void delete_nonexistent_notFound() throws Exception {
        User user = saveUser("a@abc.com");

        deleteAddress(bearer(user), "999999999")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("숫자가 아닌 addressNum은 400 INVALID_INPUT이다")
    void delete_nonNumeric_badRequest() throws Exception {
        User user = saveUser("a@abc.com");

        deleteAddress(bearer(user), "abc")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("토큰이 없으면 401이다")
    void delete_withoutToken_unauthorized() throws Exception {
        deleteAddress(null, "1").andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("하나를 지워도 같은 사용자의 다른 배송지는 남는다")
    void delete_keepsOtherAddressesOfSameUser() throws Exception {
        User user = saveUser("a@abc.com");
        Address first = saveAddress(user, "서울 1");
        Address second = saveAddress(user, "서울 2");

        deleteAddress(bearer(user), String.valueOf(first.getAddressNum())).andExpect(status().isOk());

        assertThat(exists(first.getAddressNum())).isFalse();
        assertThat(exists(second.getAddressNum())).isTrue();
    }

    @Test
    @DisplayName("배송지를 지워도 기존 주문의 deliveryAddress 문자열은 그대로다")
    void delete_doesNotAffectExistingOrders() throws Exception {
        User user = saveUser("a@abc.com");
        Address address = saveAddress(user, "서울 1");
        User sellerUser = saveUser("s@abc.com");
        Seller seller = sellerRepository.save(Seller.builder().businessNum("123-45-67890").storeName("상점").user(sellerUser).build());
        Product product = productRepository.save(Product.builder().name("상품").category(ProductCategory.ALBUM)
                .basePrice(150000).description("설명").build());
        GroupBuying gb = groupBuyingRepository.save(GroupBuying.builder().seller(seller).product(product).round(1)
                .qtyLimited(100).priceGroupbuying(99000).discountRate(34.0)
                .startAt(LocalDateTime.now().minusDays(1)).endAt(LocalDateTime.now().plusDays(1)).build());
        Order order = orderRepository.save(Order.builder().user(user).groupBuying(gb).deliveryAddress("서울 1")
                .qty(1).unitPrice(99000).totalAmount(99000).createdAt(LocalDateTime.now()).build());

        deleteAddress(bearer(user), String.valueOf(address.getAddressNum())).andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();
        assertThat(orderRepository.findById(order.getOid()).orElseThrow().getDeliveryAddress()).isEqualTo("서울 1");
    }
}
