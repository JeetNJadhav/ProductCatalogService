package com.example.productcatalog.services;

import com.example.productcatalog.dtos.CategoryDto;
import com.example.productcatalog.exception.DuplicateCategorySlugException;
import com.example.productcatalog.mapper.CategoryMapper;
import com.example.productcatalog.models.Category;
import com.example.productcatalog.repository.CategoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class CategoryService implements ICategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;

    public CategoryService(CategoryRepository categoryRepository, CategoryMapper categoryMapper) {
        this.categoryRepository = categoryRepository;
        this.categoryMapper = categoryMapper;
    }

    @Override
    @Transactional
    public CategoryDto addCategory(CategoryDto categoryDto) {
        if (categoryDto.getName() == null || categoryDto.getName().isBlank()) {
            throw new IllegalArgumentException("Category name is required");
        }
        if (categoryDto.getSlug() == null || categoryDto.getSlug().isBlank()) {
            throw new IllegalArgumentException("Category slug is required");
        }

        String slug = categoryDto.getSlug().strip();
        if (categoryRepository.existsBySlug(slug)) {
            throw new DuplicateCategorySlugException();
        }

        Category category = categoryMapper.toEntity(categoryDto);
        category.setSlug(slug);
        Category savedCategory = categoryRepository.save(category);
        return categoryMapper.toDto(savedCategory);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryDto> getAllCategories() {
        List<CategoryDto> categories = new ArrayList<>();
        for (Category category : categoryRepository.findAll()) {
            categories.add(categoryMapper.toDto(category));
        }
        return categories;
    }
}
