package com.example.productcatalog;

import com.example.productcatalog.configs.GatewayFilter;
import com.example.productcatalog.dtos.ProductDto;
import com.example.productcatalog.events.ProductDeletedEvent;
import com.example.productcatalog.exception.ProductNotFoundException;
import com.example.productcatalog.mapper.CategoryMapper;
import com.example.productcatalog.mapper.ProductMapper;
import com.example.productcatalog.models.Product;
import com.example.productcatalog.models.State;
import com.example.productcatalog.repository.CategoryRepository;
import com.example.productcatalog.repository.ProductRepository;
import com.example.productcatalog.services.DbProductService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProductSoftDeletionTest {

    private final ProductRepository repository = mock(ProductRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final DbProductService service = new DbProductService(repository, mock(CategoryRepository.class),
            new ProductMapper(new CategoryMapper()), publisher);

    @Test
    void deletionRetainsRowAndPublishesEvent() {
        Product product = new Product();
        UUID id = UUID.randomUUID();
        product.setId(id);
        when(repository.findByIdAndStateNot(id, State.DELETED)).thenReturn(Optional.of(product));

        service.deleteProductById(id.toString());

        assertEquals(State.DELETED, product.getState());
        verify(repository).save(product);
        verify(repository, never()).deleteById(id);
        verify(publisher).publishEvent(any(ProductDeletedEvent.class));
    }

    @Test
    void deletedProductCannotBeReadUpdatedOrDeletedAgain() {
        UUID id = UUID.randomUUID();
        when(repository.findByIdAndStateNot(id, State.DELETED)).thenReturn(Optional.empty());
        assertThrows(ProductNotFoundException.class, () -> service.getProductById(id.toString()));
        assertThrows(ProductNotFoundException.class, () -> service.replaceProduct(id.toString(), new ProductDto()));
        assertThrows(ProductNotFoundException.class, () -> service.deleteProductById(id.toString()));
        verifyNoInteractions(publisher);
    }

    @Test
    void rebuildRequiresVerifiedAdmin() throws Exception {
        String key = "test-only-key-012345678901234567890123456789";
        GatewayFilter filter = new GatewayFilter(key);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/products/search/reindex");
        request.setServletPath("/products/search/reindex");

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertEquals(401, response.getStatus());

        request.addHeader("X-Gateway-Key", key);
        request.addHeader("X-User-Id", UUID.randomUUID().toString());
        request.addHeader("X-User-Roles", "ROLE_USER");
        response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertEquals(403, response.getStatus());

        request.removeHeader("X-User-Roles");
        request.addHeader("X-User-Roles", "ROLE_ADMIN");
        response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertEquals(request, chain.getRequest());
    }
}
