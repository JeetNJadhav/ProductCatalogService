package com.example.productcatalog;

import com.example.productcatalog.documents.ProductDocument;
import com.example.productcatalog.dtos.ProductDto;
import com.example.productcatalog.events.ProductDeletedEvent;
import com.example.productcatalog.events.ProductSavedEvent;
import com.example.productcatalog.exception.SearchUnavailableException;
import com.example.productcatalog.mapper.ProductDocumentMapper;
import com.example.productcatalog.services.IProductService;
import com.example.productcatalog.services.ProductIndexingService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProductIndexingTest {

    private final ElasticsearchOperations operations = mock(ElasticsearchOperations.class);
    private final IndexOperations index = mock(IndexOperations.class);
    private final IProductService productService = mock(IProductService.class);
    private final ProductIndexingService service =
            new ProductIndexingService(operations, new ProductDocumentMapper(), productService);

    @Test
    void savedProductIsIndexedUsingSameId() {
        ProductDto product = new ProductDto();
        product.setId("product-id");
        when(operations.indexOps(ProductDocument.class)).thenReturn(index);
        when(index.exists()).thenReturn(true);
        service.indexProduct(new ProductSavedEvent(product));
        ArgumentCaptor<ProductDocument> captor = ArgumentCaptor.forClass(ProductDocument.class);
        verify(operations).save(captor.capture());
        assertEquals("product-id", captor.getValue().getId());
    }

    @Test
    void deletionRemovesSearchDocument() {
        when(operations.indexOps(ProductDocument.class)).thenReturn(index);
        when(index.exists()).thenReturn(true);
        service.removeProduct(new ProductDeletedEvent("product-id"));
        verify(operations).delete("product-id", ProductDocument.class);
    }

    @Test
    void indexingFailureDoesNotEscapeListener() {
        when(operations.indexOps(ProductDocument.class)).thenThrow(new IllegalStateException("offline"));
        ProductDto product = new ProductDto();
        product.setId("product-id");
        assertDoesNotThrow(() -> service.indexProduct(new ProductSavedEvent(product)));
        assertDoesNotThrow(() -> service.removeProduct(new ProductDeletedEvent("product-id")));
    }

    @Test
    void springListenerWaitsForCommitAndSkipsRollback() {
        when(operations.indexOps(ProductDocument.class)).thenReturn(index);
        when(index.exists()).thenReturn(true);
        ProductDto product = new ProductDto();
        product.setId("product-id");

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(TransactionalEventListenerFactory.class);
            context.registerBean(ProductIndexingService.class, () -> service);
            context.refresh();

            publishAndComplete(context, product, TransactionSynchronization.STATUS_ROLLED_BACK);
            verify(operations, never()).save(any(ProductDocument.class));

            publishAndComplete(context, product, TransactionSynchronization.STATUS_COMMITTED);
            verify(operations).save(any(ProductDocument.class));
        }
    }

    private void publishAndComplete(AnnotationConfigApplicationContext context, ProductDto product, int status) {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            context.publishEvent(new ProductSavedEvent(product));
            verify(operations, never()).save(any(ProductDocument.class));
            TransactionSynchronizationUtils.invokeAfterCompletion(
                    TransactionSynchronizationManager.getSynchronizations(), status);
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void rebuildCreatesMappingAndReplacesIndex() {
        when(operations.indexOps(ProductDocument.class)).thenReturn(index);
        when(index.exists()).thenReturn(true);
        when(index.delete()).thenReturn(true);
        when(index.createWithMapping()).thenReturn(true);
        when(productService.getAllProducts()).thenReturn(List.of(new ProductDto()));
        assertEquals(1, service.rebuildIndex());
        verify(index).delete();
        verify(index).createWithMapping();
        verify(index).refresh();
    }

    @Test
    void rebuildFailureReturnsUnavailable() {
        when(operations.indexOps(ProductDocument.class)).thenReturn(index);
        when(index.createWithMapping()).thenReturn(false);
        when(productService.getAllProducts()).thenReturn(List.of());
        assertThrows(SearchUnavailableException.class, service::rebuildIndex);
    }
}
