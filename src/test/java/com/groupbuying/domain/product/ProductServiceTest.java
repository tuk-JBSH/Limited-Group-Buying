package com.groupbuying.domain.product;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import com.groupbuying.domain.product.dto.ProductCreateRequest;
import com.groupbuying.domain.product.dto.ProductResponse;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.User;
import com.groupbuying.domain.user.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private SellerRepository sellerRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductSellerRepository productSellerRepository;
    @InjectMocks
    private ProductService productService;

    private ProductCreateRequest request(String description) {
        return ProductCreateRequest.builder().name("아티스트 한정판 LP 앨범").category(ProductCategory.ALBUM)
                .basePrice(150000).description(description).build();
    }

    private Seller seller() {
        User owner = User.builder().email("a@abc.com").password("hashed").name("홍길동").build();
        return Seller.builder().businessNum("123-45-67890").storeName("테크스토어").user(owner).build();
    }

    @Test
    @DisplayName("상품을 저장하고 요청한 판매자와의 취급 관계도 저장하며, 응답에 pid·basePrice 등이 담긴다")
    void createProduct_savesProductAndSellerLink() {
        // given
        Seller seller = seller();
        given(userRepository.findById(1L)).willReturn(Optional.of(User.builder().email("a@abc.com").password("h").name("n").build()));
        given(sellerRepository.findByUserUid(1L)).willReturn(Optional.of(seller));
        given(productRepository.save(any(Product.class))).willAnswer(invocation -> {
            Product saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "pid", 10L);
            return saved;
        });

        // when
        ProductResponse response = productService.createProduct(1L, request("180g 블랙 비닐 한정판 LP"));

        // then
        ArgumentCaptor<ProductSeller> linkCaptor = ArgumentCaptor.forClass(ProductSeller.class);
        verify(productSellerRepository).save(linkCaptor.capture());
        assertThat(linkCaptor.getValue().getSeller()).isSameAs(seller);
        assertThat(linkCaptor.getValue().getProduct().getPid()).isEqualTo(10L);
        assertThat(response.getPid()).isEqualTo(10L);
        assertThat(response.getName()).isEqualTo("아티스트 한정판 LP 앨범");
        assertThat(response.getCategory()).isEqualTo(ProductCategory.ALBUM);
        assertThat(response.getBasePrice()).isEqualTo(150000);
        assertThat(response.getDescription()).isEqualTo("180g 블랙 비닐 한정판 LP");
    }

    @Test
    @DisplayName("설명(description)은 선택이라 없어도(null) 등록된다")
    void createProduct_withoutDescription_succeeds() {
        given(userRepository.findById(1L)).willReturn(Optional.of(User.builder().email("a@abc.com").password("h").name("n").build()));
        given(sellerRepository.findByUserUid(1L)).willReturn(Optional.of(seller()));
        given(productRepository.save(any(Product.class))).willAnswer(invocation -> invocation.getArgument(0));

        ProductResponse response = productService.createProduct(1L, request(null));

        assertThat(response.getDescription()).isNull();
    }

    @Test
    @DisplayName("판매자 정보가 없는 사용자는 FORBIDDEN_ACCESS이고 아무것도 저장하지 않는다")
    void createProduct_notSeller_throwsForbidden() {
        given(userRepository.findById(1L)).willReturn(Optional.of(User.builder().email("a@abc.com").password("h").name("n").build()));
        given(sellerRepository.findByUserUid(1L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> productService.createProduct(1L, request("설명")))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.FORBIDDEN_ACCESS);
        verify(productRepository, never()).save(any());
        verify(productSellerRepository, never()).save(any());
    }

    @Test
    @DisplayName("존재하지 않는 사용자의 uid면 UNAUTHORIZED")
    void createProduct_unknownUser_throwsUnauthorized() {
        given(userRepository.findById(9L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> productService.createProduct(9L, request("설명")))
                .isInstanceOf(BusinessException.class).hasFieldOrPropertyWithValue("errorCode", ErrorCode.UNAUTHORIZED);
        verify(productRepository, never()).save(any());
    }
}
