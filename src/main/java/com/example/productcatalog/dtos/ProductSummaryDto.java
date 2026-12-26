package com.example.productcatalog.dtos;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class ProductSummaryDto {
    private String id;
    private String name;
    private String brand;
    private BigDecimal price;
    private String slug;
    private String primaryImageUrl;
    private String primaryImageAltText;
}
