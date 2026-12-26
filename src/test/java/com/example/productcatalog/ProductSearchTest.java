package com.example.productcatalog;

import com.example.productcatalog.documents.ProductDocument;
import com.example.productcatalog.dtos.CategoryDto;
import com.example.productcatalog.dtos.ProductDto;
import com.example.productcatalog.dtos.ProductImageDto;
import com.example.productcatalog.dtos.ProductSearchRequestDto;
import com.example.productcatalog.dtos.ProductSearchResponseDto;
import com.example.productcatalog.exception.SearchUnavailableException;
import com.example.productcatalog.mapper.ProductDocumentMapper;
import com.example.productcatalog.services.ProductSearchService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProductSearchTest {

    private final ElasticsearchOperations operations = mock(ElasticsearchOperations.class);
    private final ProductDocumentMapper mapper = new ProductDocumentMapper();
    private final ProductSearchService service = new ProductSearchService(operations, mapper);

    @Test
    void mapsSearchProjectionWithPrimaryImageAndPrice() {
        ProductDto product = new ProductDto();
        product.setId(UUID.randomUUID().toString());
        product.setName("Headphones");
        product.setPrice(new BigDecimal("1234.56"));
        CategoryDto category = new CategoryDto();
        category.setId(UUID.randomUUID());
        product.setCategories(List.of(category));

        ProductImageDto first = new ProductImageDto();
        first.setUrl("first");
        first.setDisplayOrder(0);
        ProductImageDto primary = new ProductImageDto();
        primary.setUrl("primary");
        primary.setDisplayOrder(2);
        primary.setPrimary(true);
        product.setImages(List.of(first, primary));

        ProductDocument document = mapper.toDocument(product);
        assertEquals(product.getId(), document.getId());
        assertEquals(List.of(category.getId().toString()), document.getCategoryIds());
        assertEquals("primary", document.getPrimaryImageUrl());
        assertEquals(product.getPrice(), mapper.toSummary(document).getPrice());
    }

    @Test
    void choosesLowestDisplayOrderWhenNoPrimaryAndAllowsMissingImage() {
        ProductDto product = new ProductDto();
        assertNull(mapper.toDocument(product).getPrimaryImageUrl());
        ProductImageDto later = new ProductImageDto();
        later.setUrl("later");
        later.setDisplayOrder(3);
        ProductImageDto earlier = new ProductImageDto();
        earlier.setUrl("earlier");
        earlier.setDisplayOrder(1);
        product.setImages(List.of(later, earlier));
        assertEquals("earlier", mapper.toDocument(product).getPrimaryImageUrl());
    }

    @Test
    @SuppressWarnings("unchecked")
    void buildsFuzzySearchWithFiltersSortingAndPagination() {
        ProductSearchRequestDto request = new ProductSearchRequestDto();
        request.setKeyword("hedphones");
        request.setBrand("JBL");
        request.setCategoryId(UUID.randomUUID().toString());
        request.setMinPrice(new BigDecimal("100.25"));
        request.setMaxPrice(new BigDecimal("5000"));
        request.setSort("priceAsc");
        request.setPage(1);
        request.setSize(10);

        SearchHits<ProductDocument> hits = mock(SearchHits.class);
        SearchHit<ProductDocument> hit = mock(SearchHit.class);
        ProductDocument document = new ProductDocument();
        document.setName("Headphones");
        when(hit.getContent()).thenReturn(document);
        when(hits.iterator()).thenReturn(List.of(hit).iterator());
        when(hits.getTotalHits()).thenReturn(21L);
        when(operations.search(any(NativeQuery.class), eq(ProductDocument.class))).thenReturn(hits);

        ProductSearchResponseDto response = service.searchProducts(request);
        ArgumentCaptor<NativeQuery> captor = ArgumentCaptor.forClass(NativeQuery.class);
        verify(operations).search(captor.capture(), eq(ProductDocument.class));
        NativeQuery query = captor.getValue();
        assertEquals("AUTO", query.getQuery().bool().must().get(0).multiMatch().fuzziness());
        assertEquals(List.of("name^3", "brand^2", "description"),
                query.getQuery().bool().must().get(0).multiMatch().fields());
        assertEquals(3, query.getQuery().bool().filter().size());
        assertEquals("price", query.getSortOptions().get(0).field().field());
        assertEquals("id", query.getSortOptions().get(1).field().field());
        assertEquals(1, query.getPageable().getPageNumber());
        assertEquals(3, response.getTotalPages());
        assertEquals("Headphones", response.getProducts().get(0).getName());
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchWithoutKeywordUsesNameSortingAndNoFilters() {
        SearchHits<ProductDocument> hits = mock(SearchHits.class);
        List<SearchHit<ProductDocument>> emptyHits = List.of();
        when(hits.iterator()).thenReturn(emptyHits.iterator());
        when(operations.search(any(NativeQuery.class), eq(ProductDocument.class))).thenReturn(hits);

        ProductSearchResponseDto response = service.searchProducts(new ProductSearchRequestDto());
        ArgumentCaptor<NativeQuery> captor = ArgumentCaptor.forClass(NativeQuery.class);
        verify(operations).search(captor.capture(), eq(ProductDocument.class));

        NativeQuery query = captor.getValue();
        assertTrue(query.getQuery().bool().must().get(0).isMatchAll());
        assertTrue(query.getQuery().bool().filter().isEmpty());
        assertEquals("name.keyword", query.getSortOptions().get(0).field().field());
        assertEquals("id", query.getSortOptions().get(1).field().field());
        assertTrue(response.getProducts().isEmpty());
        assertEquals(0, response.getTotalPages());
    }

    @Test
    void rejectsInvalidPageWindowNegativePriceAndCategory() {
        ProductSearchRequestDto request = new ProductSearchRequestDto();
        request.setPage(500);
        assertThrows(IllegalArgumentException.class, () -> service.searchProducts(request));
        request.setPage(0);
        request.setMaxPrice(new BigDecimal("-1"));
        assertThrows(IllegalArgumentException.class, () -> service.searchProducts(request));
        request.setMaxPrice(null);
        request.setCategoryId("invalid");
        assertThrows(IllegalArgumentException.class, () -> service.searchProducts(request));
        verifyNoInteractions(operations);
    }

    @Test
    void invalidParametersAreRejectedBeforeSearch() {
        ProductSearchRequestDto request = new ProductSearchRequestDto();
        request.setSize(101);
        assertThrows(IllegalArgumentException.class, () -> service.searchProducts(request));
        request.setSize(20);
        request.setMinPrice(new BigDecimal("10"));
        request.setMaxPrice(new BigDecimal("1"));
        assertThrows(IllegalArgumentException.class, () -> service.searchProducts(request));
        request.setMinPrice(null);
        request.setSort("wrong");
        assertThrows(IllegalArgumentException.class, () -> service.searchProducts(request));
        verifyNoInteractions(operations);
    }

    @Test
    void unavailableSearchIsNotReturnedAsEmptyResults() {
        when(operations.search(any(NativeQuery.class), eq(ProductDocument.class)))
                .thenThrow(new IllegalStateException("offline"));
        assertThrows(SearchUnavailableException.class,
                () -> service.searchProducts(new ProductSearchRequestDto()));
    }
}
