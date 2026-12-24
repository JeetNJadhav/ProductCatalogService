package com.example.productcatalog.services;

import com.example.productcatalog.dtos.CategoryDto;

import java.util.List;

public interface ICategoryService {

    CategoryDto addCategory(CategoryDto category);

    List<CategoryDto> getAllCategories();
}
