package com.groupbuying.domain.product.dto;

import com.groupbuying.domain.product.Product;
import com.groupbuying.domain.product.ProductCategory;
import lombok.Getter;

@Getter
public class ProductResponse {
    private final Long pid;
    private final String name;
    private final ProductCategory category;
    private final int basePrice;
    private final String description;

    private ProductResponse(Long pid, String name, ProductCategory category, int basePrice, String description) {
        this.pid = pid;
        this.name = name;
        this.basePrice = basePrice;
        this.category = category;
        this.description = description;
    }

    public static ProductResponse from(Product product) {
        return new ProductResponse(product.getPid(), product.getName(), product.getCategory(), product.getBasePrice(), product.getDescription());
    }
}
