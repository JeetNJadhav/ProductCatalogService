package com.example.productcatalog.dtos;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class ProductSearchResponseDto {
    private List<ProductSummaryDto> products;
    private int page;
    private int size;
    private long totalElements;
    private long totalPages;
}
