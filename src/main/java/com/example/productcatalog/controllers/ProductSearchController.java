package com.example.productcatalog.controllers;

import com.example.productcatalog.dtos.ProductSearchRequestDto;
import com.example.productcatalog.dtos.ProductSearchResponseDto;
import com.example.productcatalog.services.ProductIndexingService;
import com.example.productcatalog.services.ProductSearchService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/products/search")
@ConditionalOnProperty(name = "catalog.product-source", havingValue = "db", matchIfMissing = true)
public class ProductSearchController {

    private final ProductSearchService productSearchService;
    private final ProductIndexingService productIndexingService;

    public ProductSearchController(ProductSearchService productSearchService,
                                   ProductIndexingService productIndexingService) {
        this.productSearchService = productSearchService;
        this.productIndexingService = productIndexingService;
    }

    @GetMapping
    public ResponseEntity<ProductSearchResponseDto> searchProducts(
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "categoryId", required = false) String categoryId,
            @RequestParam(name = "brand", required = false) String brand,
            @RequestParam(name = "minPrice", required = false) BigDecimal minPrice,
            @RequestParam(name = "maxPrice", required = false) BigDecimal maxPrice,
            @RequestParam(name = "sort", defaultValue = "relevance") String sort,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        ProductSearchRequestDto request = new ProductSearchRequestDto();
        request.setKeyword(keyword);
        request.setCategoryId(categoryId);
        request.setBrand(brand);
        request.setMinPrice(minPrice);
        request.setMaxPrice(maxPrice);
        request.setSort(sort);
        request.setPage(page);
        request.setSize(size);
        return ResponseEntity.ok(productSearchService.searchProducts(request));
    }

    // GatewayFilter requires verified ROLE_ADMIN for this POST.
    @PostMapping("/reindex")
    public ResponseEntity<Map<String, Integer>> rebuildIndex() {
        return ResponseEntity.ok(Map.of("indexedCount", productIndexingService.rebuildIndex()));
    }
}
