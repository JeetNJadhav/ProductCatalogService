package com.example.productcatalog.services;

import co.elastic.clients.elasticsearch._types.FieldSort;
import co.elastic.clients.elasticsearch._types.ScoreSort;
import co.elastic.clients.elasticsearch._types.SortOptions;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.MatchAllQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.MultiMatchQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch._types.query_dsl.RangeQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.TermQuery;
import co.elastic.clients.json.JsonData;
import com.example.productcatalog.documents.ProductDocument;
import com.example.productcatalog.dtos.ProductSearchRequestDto;
import com.example.productcatalog.dtos.ProductSearchResponseDto;
import com.example.productcatalog.dtos.ProductSummaryDto;
import com.example.productcatalog.exception.SearchUnavailableException;
import com.example.productcatalog.mapper.ProductDocumentMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "catalog.product-source", havingValue = "db", matchIfMissing = true)
public class ProductSearchService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_RESULT_WINDOW = 10000;

    private final ElasticsearchOperations elasticsearchOperations;
    private final ProductDocumentMapper productDocumentMapper;

    public ProductSearchService(ElasticsearchOperations elasticsearchOperations,
                                ProductDocumentMapper productDocumentMapper) {
        this.elasticsearchOperations = elasticsearchOperations;
        this.productDocumentMapper = productDocumentMapper;
    }

    public ProductSearchResponseDto searchProducts(ProductSearchRequestDto request) {
        validateRequest(request);
        NativeQuery query = buildQuery(request);
        SearchHits<ProductDocument> searchHits = executeSearch(query);
        return toResponse(request, searchHits);
    }

    private SearchHits<ProductDocument> executeSearch(NativeQuery query) {
        try {
            return elasticsearchOperations.search(query, ProductDocument.class);
        } catch (RuntimeException exception) {
            throw new SearchUnavailableException("Product search is unavailable. Please try again later.", exception);
        }
    }

    private ProductSearchResponseDto toResponse(ProductSearchRequestDto request,
                                                SearchHits<ProductDocument> searchHits) {
        List<ProductSummaryDto> products = new ArrayList<>();
        for (SearchHit<ProductDocument> hit : searchHits) {
            products.add(productDocumentMapper.toSummary(hit.getContent()));
        }

        ProductSearchResponseDto response = new ProductSearchResponseDto();
        response.setProducts(products);
        response.setPage(request.getPage());
        response.setSize(request.getSize());
        long totalHits = searchHits.getTotalHits();
        response.setTotalElements(totalHits);
        response.setTotalPages(totalHits / request.getSize()
                + (totalHits % request.getSize() == 0 ? 0 : 1));
        return response;
    }

    private void validateRequest(ProductSearchRequestDto request) {
        validatePagination(request.getPage(), request.getSize());
        validatePriceRange(request.getMinPrice(), request.getMaxPrice());
        normalizeCategoryId(request);
    }

    private void validatePagination(int page, int size) {
        boolean invalidPage = page < 0 || size < 1 || size > MAX_PAGE_SIZE;
        long requestedHits = ((long) page + 1) * size;
        if (invalidPage || requestedHits > MAX_RESULT_WINDOW) {
            throw new IllegalArgumentException("Invalid pagination parameters (maximum result window: 10000)");
        }
    }

    private void validatePriceRange(BigDecimal minPrice, BigDecimal maxPrice) {
        if (isNegative(minPrice) || isNegative(maxPrice)) {
            throw new IllegalArgumentException("Price cannot be negative");
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new IllegalArgumentException("Minimum price cannot exceed maximum price");
        }
    }

    private boolean isNegative(BigDecimal price) {
        return price != null && price.compareTo(BigDecimal.ZERO) < 0;
    }

    private void normalizeCategoryId(ProductSearchRequestDto request) {
        if (!hasText(request.getCategoryId())) {
            return;
        }
        try {
            request.setCategoryId(UUID.fromString(request.getCategoryId().trim()).toString());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid category ID");
        }
    }

    private NativeQuery buildQuery(ProductSearchRequestDto request) {
        BoolQuery.Builder queryBuilder = new BoolQuery.Builder();
        queryBuilder.must(buildKeywordQuery(request.getKeyword()));
        addFilters(queryBuilder, request);

        return NativeQuery.builder()
                .withQuery(new Query.Builder().bool(queryBuilder.build()).build())
                .withSort(buildSort(request))
                .withPageable(PageRequest.of(request.getPage(), request.getSize()))
                .withTrackTotalHits(true)
                .build();
    }

    private Query buildKeywordQuery(String keyword) {
        if (!hasText(keyword)) {
            return new Query.Builder().matchAll(new MatchAllQuery.Builder().build()).build();
        }

        MultiMatchQuery searchQuery = new MultiMatchQuery.Builder()
                .query(keyword.trim())
                .fields("name^3", "brand^2", "description")
                .fuzziness("AUTO")
                .build();
        return new Query.Builder().multiMatch(searchQuery).build();
    }

    private void addFilters(BoolQuery.Builder queryBuilder, ProductSearchRequestDto request) {
        if (hasText(request.getCategoryId())) {
            queryBuilder.filter(exactMatch("categoryIds", request.getCategoryId()));
        }
        if (hasText(request.getBrand())) {
            queryBuilder.filter(exactMatch("brand.keyword", request.getBrand().trim()));
        }
        if (request.getMinPrice() != null || request.getMaxPrice() != null) {
            queryBuilder.filter(buildPriceRangeQuery(request.getMinPrice(), request.getMaxPrice()));
        }
    }

    private Query buildPriceRangeQuery(BigDecimal minPrice, BigDecimal maxPrice) {
        RangeQuery.Builder priceQuery = new RangeQuery.Builder().field("price");
        if (minPrice != null) {
            priceQuery.gte(JsonData.of(minPrice));
        }
        if (maxPrice != null) {
            priceQuery.lte(JsonData.of(maxPrice));
        }
        return new Query.Builder().range(priceQuery.build()).build();
    }

    private Query exactMatch(String field, String value) {
        TermQuery termQuery = new TermQuery.Builder().field(field).value(value).build();
        return new Query.Builder().term(termQuery).build();
    }

    private List<SortOptions> buildSort(ProductSearchRequestDto request) {
        SortOptions primarySort = resolveSort(request);
        return List.of(primarySort, fieldSort("id", SortOrder.Asc));
    }

    private SortOptions resolveSort(ProductSearchRequestDto request) {
        String sort = request.getSort();
        if (sort == null) {
            throw new IllegalArgumentException("Invalid sort value");
        }

        switch (sort) {
            case "relevance":
                if (hasText(request.getKeyword())) {
                    return new SortOptions.Builder()
                            .score(new ScoreSort.Builder().order(SortOrder.Desc).build()).build();
                }
                return fieldSort("name.keyword", SortOrder.Asc);
            case "priceAsc":
                return fieldSort("price", SortOrder.Asc);
            case "priceDesc":
                return fieldSort("price", SortOrder.Desc);
            case "nameAsc":
                return fieldSort("name.keyword", SortOrder.Asc);
            case "nameDesc":
                return fieldSort("name.keyword", SortOrder.Desc);
            case "brandAsc":
                return fieldSort("brand.keyword", SortOrder.Asc);
            case "brandDesc":
                return fieldSort("brand.keyword", SortOrder.Desc);
            default:
                throw new IllegalArgumentException("Invalid sort value");
        }
    }

    private SortOptions fieldSort(String field, SortOrder order) {
        return new SortOptions.Builder()
                .field(new FieldSort.Builder().field(field).order(order).missing("_last").build())
                .build();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
