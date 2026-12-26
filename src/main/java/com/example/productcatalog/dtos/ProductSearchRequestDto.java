package com.example.productcatalog.dtos;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class ProductSearchRequestDto {
    private String keyword;
    private String categoryId;
    private String brand;
    private BigDecimal minPrice;
    private BigDecimal maxPrice;
    private String sort = "relevance";
    private int page = 0;
    private int size = 20;
}
