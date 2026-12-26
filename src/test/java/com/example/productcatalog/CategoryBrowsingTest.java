package com.example.productcatalog;

import com.example.productcatalog.controllers.CategoryController;
import com.example.productcatalog.controllers.ProductController;
import com.example.productcatalog.dtos.CategoryDto;
import com.example.productcatalog.dtos.ProductDto;
import com.example.productcatalog.exception.ControllerAdvisor;
import com.example.productcatalog.exception.DuplicateCategorySlugException;
import com.example.productcatalog.mapper.CategoryMapper;
import com.example.productcatalog.mapper.ProductMapper;
import com.example.productcatalog.models.Category;
import com.example.productcatalog.models.Product;
import com.example.productcatalog.models.State;
import org.springframework.context.ApplicationEventPublisher;
import com.example.productcatalog.repository.CategoryRepository;
import com.example.productcatalog.repository.ProductRepository;
import com.example.productcatalog.services.CategoryService;
import com.example.productcatalog.services.DbProductService;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CategoryBrowsingTest {

    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final CategoryMapper mapper = new CategoryMapper();
    private final CategoryController categoryController =
            new CategoryController(new CategoryService(categories, mapper));
    private final ProductController productController =
            new ProductController(new DbProductService(products, categories, new ProductMapper(mapper), mock(ApplicationEventPublisher.class)));

    @Test
    void createAndListReturnTheSavedCategoryId() {
        CategoryDto request = new CategoryDto();
        request.setName("Phones");
        request.setSlug("phones");
        Category saved = mapper.toEntity(request);
        saved.setId(UUID.randomUUID());
        when(categories.save(any(Category.class))).thenReturn(saved);
        when(categories.findAll()).thenReturn(List.of(saved));

        ResponseEntity<CategoryDto> response = categoryController.addCategory(request);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(saved.getId(), response.getBody().getId());
        assertEquals(saved.getId(), categoryController.getAllCategories().getBody().get(0).getId());
    }

    @Test
    void missingAndBlankSlugsAreRejectedBeforeSaving() {
        CategoryDto request = new CategoryDto();
        request.setName("Phones");
        assertThrows(IllegalArgumentException.class, () -> categoryController.addCategory(request));
        request.setSlug("  ");
        assertThrows(IllegalArgumentException.class, () -> categoryController.addCategory(request));
        verifyNoInteractions(categories);
    }

    @Test
    void duplicateSlugWithDifferentNameReturnsConflict() {
        CategoryDto request = new CategoryDto();
        request.setName("Mobile devices");
        request.setSlug(" phones ");
        when(categories.existsBySlug("phones")).thenReturn(true);

        DuplicateCategorySlugException exception = assertThrows(DuplicateCategorySlugException.class,
                () -> categoryController.addCategory(request));
        assertEquals(HttpStatus.CONFLICT, new ControllerAdvisor().handleDuplicateCategorySlug(exception).getStatusCode());
    }

    @Test
    void mysqlDuplicateKeyReturnsConflict() {
        SQLException duplicate = new SQLException("Duplicate entry", "23000", 1062);
        DataIntegrityViolationException exception = new DataIntegrityViolationException("Insert failed", duplicate);

        ResponseEntity<String> response = new ControllerAdvisor().handleDataIntegrityViolationException(exception);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("Duplicate entry already exists", response.getBody());
    }

    @Test
    void otherIntegrityErrorsKeepTheExistingFallback() {
        SQLException foreignKey = new SQLException("Foreign key violation", "23000", 1452);
        DataIntegrityViolationException exception = new DataIntegrityViolationException("Insert failed", foreignKey);

        ResponseEntity<String> response = new ControllerAdvisor().handleDataIntegrityViolationException(exception);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    }

    @Test
    void missingFilterReturnsAllProducts() {
        when(products.findAllByStateNot(State.DELETED)).thenReturn(List.of(new Product(), new Product()));
        assertEquals(2, productController.getAllProducts(null).getBody().size());
    }

    @Test
    void categoryFilterUsesTheRequestedIdAndMapsTheCategory() {
        Category category = new Category();
        category.setId(UUID.randomUUID());
        Product phone = new Product();
        phone.setName("Phone");
        phone.getCategories().add(category);
        when(products.findByCategories_IdAndStateNot(category.getId(), State.DELETED)).thenReturn(List.of(phone));

        List<ProductDto> result = productController.getAllProducts(category.getId().toString()).getBody();
        assertEquals(1, result.size());
        assertEquals("Phone", result.get(0).getName());
        assertEquals(category.getId(), result.get(0).getCategories().get(0).getId());
    }

    @Test
    void invalidFilterDoesNotQueryTheDatabase() {
        assertThrows(IllegalArgumentException.class, () -> productController.getAllProducts("invalid"));
        verifyNoInteractions(products);
    }
}
