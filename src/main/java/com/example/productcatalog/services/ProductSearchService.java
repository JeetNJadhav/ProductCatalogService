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

        SearchHits<ProductDocument> searchHits;
        try {
            searchHits = elasticsearchOperations.search(query, ProductDocument.class);
        } catch (RuntimeException exception) {
            throw new SearchUnavailableException("Product search is unavailable. Please try again later.", exception);
        }

        List<ProductSummaryDto> products = new ArrayList<>();
        for (SearchHit<ProductDocument> hit : searchHits) {
            products.add(productDocumentMapper.toSummary(hit.getContent()));
        }

        ProductSearchResponseDto response = new ProductSearchResponseDto();
        response.setProducts(products);
        response.setPage(request.getPage());
        response.setSize(request.getSize());
        response.setTotalElements(searchHits.getTotalHits());
        long totalHits = searchHits.getTotalHits();
        response.setTotalPages(totalHits / request.getSize()
                + (totalHits % request.getSize() == 0 ? 0 : 1));
        return response;
    }

    private void validateRequest(ProductSearchRequestDto request) {
        if (request.getPage() < 0 || request.getSize() < 1 || request.getSize() > MAX_PAGE_SIZE
                || ((long) request.getPage() + 1) * request.getSize() > MAX_RESULT_WINDOW) {
            throw new IllegalArgumentException("Invalid pagination parameters (maximum result window: 10000)");
        }
        if (request.getMinPrice() != null && request.getMinPrice().compareTo(BigDecimal.ZERO) < 0
                || request.getMaxPrice() != null && request.getMaxPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Price cannot be negative");
        }
        if (request.getMinPrice() != null && request.getMaxPrice() != null
                && request.getMinPrice().compareTo(request.getMaxPrice()) > 0) {
            throw new IllegalArgumentException("Minimum price cannot exceed maximum price");
        }
        if (hasText(request.getCategoryId())) {
            try {
                request.setCategoryId(UUID.fromString(request.getCategoryId().trim()).toString());
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("Invalid category ID");
            }
        }
    }

    private NativeQuery buildQuery(ProductSearchRequestDto request) {
        BoolQuery.Builder queryBuilder = new BoolQuery.Builder();
        if (hasText(request.getKeyword())) {
            MultiMatchQuery searchQuery = new MultiMatchQuery.Builder()
                    .query(request.getKeyword().trim())
                    .fields("name^3", "brand^2", "description")
                    .fuzziness("AUTO")
                    .build();
            queryBuilder.must(new Query.Builder().multiMatch(searchQuery).build());
        } else {
            queryBuilder.must(new Query.Builder().matchAll(new MatchAllQuery.Builder().build()).build());
        }

        if (hasText(request.getCategoryId())) {
            queryBuilder.filter(exactMatch("categoryIds", request.getCategoryId()));
        }
        if (hasText(request.getBrand())) {
            queryBuilder.filter(exactMatch("brand.keyword", request.getBrand().trim()));
        }
        if (request.getMinPrice() != null || request.getMaxPrice() != null) {
            RangeQuery.Builder priceQuery = new RangeQuery.Builder().field("price");
            if (request.getMinPrice() != null) {
                priceQuery.gte(JsonData.of(request.getMinPrice()));
            }
            if (request.getMaxPrice() != null) {
                priceQuery.lte(JsonData.of(request.getMaxPrice()));
            }
            queryBuilder.filter(new Query.Builder().range(priceQuery.build()).build());
        }

        return NativeQuery.builder()
                .withQuery(new Query.Builder().bool(queryBuilder.build()).build())
                .withSort(buildSort(request))
                .withPageable(PageRequest.of(request.getPage(), request.getSize()))
                .withTrackTotalHits(true)
                .build();
    }

    private Query exactMatch(String field, String value) {
        TermQuery termQuery = new TermQuery.Builder().field(field).value(value).build();
        return new Query.Builder().term(termQuery).build();
    }

    private List<SortOptions> buildSort(ProductSearchRequestDto request) {
        List<SortOptions> sorts = new ArrayList<>();
        String sort = request.getSort();
        if (sort == null) {
            throw new IllegalArgumentException("Invalid sort value");
        }
        switch (sort) {
            case "relevance":
                if (hasText(request.getKeyword())) {
                    sorts.add(new SortOptions.Builder()
                            .score(new ScoreSort.Builder().order(SortOrder.Desc).build()).build());
                } else {
                    sorts.add(fieldSort("name.keyword", SortOrder.Asc));
                }
                break;
            case "priceAsc":
                sorts.add(fieldSort("price", SortOrder.Asc));
                break;
            case "priceDesc":
                sorts.add(fieldSort("price", SortOrder.Desc));
                break;
            case "nameAsc":
                sorts.add(fieldSort("name.keyword", SortOrder.Asc));
                break;
            case "nameDesc":
                sorts.add(fieldSort("name.keyword", SortOrder.Desc));
                break;
            case "brandAsc":
                sorts.add(fieldSort("brand.keyword", SortOrder.Asc));
                break;
            case "brandDesc":
                sorts.add(fieldSort("brand.keyword", SortOrder.Desc));
                break;
            default:
                throw new IllegalArgumentException("Invalid sort value");
        }
        sorts.add(fieldSort("id", SortOrder.Asc));
        return sorts;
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
