package com.example.productcatalog.mapper;

import com.example.productcatalog.documents.ProductDocument;
import com.example.productcatalog.dtos.CategoryDto;
import com.example.productcatalog.dtos.ProductDto;
import com.example.productcatalog.dtos.ProductImageDto;
import com.example.productcatalog.dtos.ProductSummaryDto;
import org.springframework.stereotype.Component;

@Component
public class ProductDocumentMapper {

    public ProductDocument toDocument(ProductDto product) {
        ProductDocument document = new ProductDocument();
        document.setId(product.getId());
        document.setName(product.getName());
        document.setDescription(product.getDescription());
        document.setBrand(product.getBrand());
        document.setPrice(product.getPrice());
        document.setSlug(product.getSlug());

        if (product.getCategories() != null) {
            for (CategoryDto category : product.getCategories()) {
                if (category.getId() != null) {
                    document.getCategoryIds().add(category.getId().toString());
                }
            }
        }

        ProductImageDto primaryImage = findPrimaryImage(product);
        if (primaryImage != null) {
            document.setPrimaryImageUrl(primaryImage.getUrl());
            document.setPrimaryImageAltText(primaryImage.getAltText());
        }
        return document;
    }

    private ProductImageDto findPrimaryImage(ProductDto product) {
        ProductImageDto selectedImage = null;
        if (product.getImages() == null) {
            return null;
        }
        for (ProductImageDto image : product.getImages()) {
            if (image.getUrl() == null || image.getUrl().isBlank()) {
                continue;
            }
            if (isPreferredImage(image, selectedImage)) {
                selectedImage = image;
            }
        }
        return selectedImage;
    }

    private boolean isPreferredImage(ProductImageDto image, ProductImageDto selectedImage) {
        if (selectedImage == null) {
            return true;
        }
        if (image.isPrimary() != selectedImage.isPrimary()) {
            return image.isPrimary();
        }
        return image.getDisplayOrder() < selectedImage.getDisplayOrder();
    }

    public ProductSummaryDto toSummary(ProductDocument document) {
        ProductSummaryDto summary = new ProductSummaryDto();
        summary.setId(document.getId());
        summary.setName(document.getName());
        summary.setBrand(document.getBrand());
        summary.setPrice(document.getPrice());
        summary.setSlug(document.getSlug());
        summary.setPrimaryImageUrl(document.getPrimaryImageUrl());
        summary.setPrimaryImageAltText(document.getPrimaryImageAltText());
        return summary;
    }
}
