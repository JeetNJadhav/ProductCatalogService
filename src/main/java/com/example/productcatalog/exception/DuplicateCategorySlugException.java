package com.example.productcatalog.exception;

public class DuplicateCategorySlugException extends RuntimeException {
    public DuplicateCategorySlugException() {
        super("Category slug already exists");
    }
}
