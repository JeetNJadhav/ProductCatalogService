package com.example.productcatalog.events;

import com.example.productcatalog.dtos.ProductDto;
import lombok.Getter;

@Getter
public class ProductSavedEvent {
    private final ProductDto product;

    public ProductSavedEvent(ProductDto product) {
        this.product = product;
    }
}
