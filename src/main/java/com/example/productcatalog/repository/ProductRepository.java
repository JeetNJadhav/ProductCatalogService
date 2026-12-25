package com.example.productcatalog.repository;

import com.example.productcatalog.models.Product;
import com.example.productcatalog.models.State;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    List<Product> findAllByStateNot(State state);

    Optional<Product> findByIdAndStateNot(UUID id, State state);

    List<Product> findByCategories_IdAndStateNot(UUID categoryId, State state);

    List<Product> findByIdInAndStateNot(List<UUID> ids, State state);
}
