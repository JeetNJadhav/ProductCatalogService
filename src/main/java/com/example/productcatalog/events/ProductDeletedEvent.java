package com.example.productcatalog.events;

import lombok.Getter;

@Getter
public class ProductDeletedEvent {
    private final String productId;

    public ProductDeletedEvent(String productId) {
        this.productId = productId;
    }
}
