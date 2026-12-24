package com.example.productcatalog.repository;

import com.example.productcatalog.models.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    List<Product> findByCategories_Id(UUID categoryId);
}
