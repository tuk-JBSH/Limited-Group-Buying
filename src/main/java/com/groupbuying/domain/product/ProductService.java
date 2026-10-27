package com.groupbuying.domain.product;

import com.groupbuying.common.exception.ForbiddenException;
import com.groupbuying.common.exception.UnauthorizedException;
import com.groupbuying.domain.product.dto.ProductCreateRequest;
import com.groupbuying.domain.product.dto.ProductResponse;
import com.groupbuying.domain.seller.Seller;
import com.groupbuying.domain.seller.SellerRepository;
import com.groupbuying.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductService {
    private final UserRepository userRepository;
    private final SellerRepository sellerRepository;
    private final ProductRepository productRepository;
    private final ProductSellerRepository productSellerRepository;

    @Transactional
    public ProductResponse createProduct(Long uid, ProductCreateRequest productCreateRequest) {
        userRepository.findById(uid).orElseThrow(UnauthorizedException::new);
        Seller seller = sellerRepository.findByUserUid(uid).orElseThrow(ForbiddenException::new);

        String name = productCreateRequest.getName();
        ProductCategory category = productCreateRequest.getCategory();
        int basePrice = productCreateRequest.getBasePrice();
        String description = productCreateRequest.getDescription();

        Product product = Product.builder()
                .name(name).category(category).basePrice(basePrice).description(description).build();

        Product savedProduct = productRepository.save(product);

        ProductSeller productSeller =  ProductSeller.builder()
                .product(savedProduct).seller(seller).build();
        productSellerRepository.save(productSeller);

        return ProductResponse.from(savedProduct);
    }
}
