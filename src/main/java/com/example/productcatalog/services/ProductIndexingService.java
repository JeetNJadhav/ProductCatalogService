package com.example.productcatalog.services;

import com.example.productcatalog.documents.ProductDocument;
import com.example.productcatalog.dtos.ProductDto;
import com.example.productcatalog.events.ProductDeletedEvent;
import com.example.productcatalog.events.ProductSavedEvent;
import com.example.productcatalog.exception.SearchUnavailableException;
import com.example.productcatalog.mapper.ProductDocumentMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.ArrayList;
import java.util.List;

@Service
@ConditionalOnProperty(name = "catalog.product-source", havingValue = "db", matchIfMissing = true)
public class ProductIndexingService {

    private static final Logger log = LoggerFactory.getLogger(ProductIndexingService.class);
    private final ElasticsearchOperations elasticsearchOperations;
    private final ProductDocumentMapper productDocumentMapper;
    private final IProductService productService;

    public ProductIndexingService(ElasticsearchOperations elasticsearchOperations,
                                  ProductDocumentMapper productDocumentMapper,
                                  IProductService productService) {
        this.elasticsearchOperations = elasticsearchOperations;
        this.productDocumentMapper = productDocumentMapper;
        this.productService = productService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void indexProduct(ProductSavedEvent event) {
        try {
            requireIndex();
            elasticsearchOperations.save(productDocumentMapper.toDocument(event.getProduct()));
        } catch (RuntimeException exception) {
            log.error("Product {} was saved in MySQL but search indexing failed. Rebuild the index.",
                    event.getProduct().getId(), exception);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void removeProduct(ProductDeletedEvent event) {
        try {
            requireIndex();
            elasticsearchOperations.delete(event.getProductId(), ProductDocument.class);
        } catch (RuntimeException exception) {
            log.error("Product {} was deleted in MySQL but search index removal failed. Rebuild the index.",
                    event.getProductId(), exception);
        }
    }

    private void requireIndex() {
        if (!elasticsearchOperations.indexOps(ProductDocument.class).exists()) {
            throw new SearchUnavailableException("Products index is not initialized. Rebuild the index first.");
        }
    }

    // Run during a maintenance window without concurrent product mutations.
    // Read and map MySQL data before deleting the old projection.
    public int rebuildIndex() {
        List<ProductDocument> documents = loadProductDocuments();

        try {
            IndexOperations indexOperations = elasticsearchOperations.indexOps(ProductDocument.class);
            recreateIndex(indexOperations);
            if (!documents.isEmpty()) {
                elasticsearchOperations.save(documents);
            }
            indexOperations.refresh();
            return documents.size();
        } catch (RuntimeException exception) {
            log.error("Products index rebuild failed. The projection may be incomplete; retry the rebuild.",
                    exception);
            throw new SearchUnavailableException("Product index rebuild failed. Retry after resolving the error.",
                    exception);
        }
    }

    private List<ProductDocument> loadProductDocuments() {
        List<ProductDocument> documents = new ArrayList<>();
        for (ProductDto product : productService.getAllProducts()) {
            documents.add(productDocumentMapper.toDocument(product));
        }
        return documents;
    }

    private void recreateIndex(IndexOperations indexOperations) {
        if (indexOperations.exists() && !indexOperations.delete()) {
            throw new SearchUnavailableException("Unable to delete the existing products index.");
        }
        if (!indexOperations.createWithMapping()) {
            throw new SearchUnavailableException("Unable to create the products index.");
        }
    }
}
