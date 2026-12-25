package com.bapidigital.service;

import com.bapidigital.model.Category;
import com.bapidigital.repository.CategoryRepository;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class CategoryService {
    private final CategoryRepository categoryRepository;
    private final com.bapidigital.repository.ProductRepository products;

    public CategoryService(CategoryRepository categoryRepository, com.bapidigital.repository.ProductRepository products) {
        this.products = products;
        this.categoryRepository = categoryRepository;
    }

    public List<Category> getAllCategories() {
        return categoryRepository.findAll();
    }

    public Category createCategory(Category category) {
        if (category.getName() == null || category.getName().isBlank()) {
            throw new IllegalArgumentException("Category name is required");
        }
        category.setName(category.getName().trim());
        ProductService.tooLong(category.getName(), 60, "Category name");
        ProductService.tooLong(category.getIcon(), 40, "Icon");
        if (categoryRepository.findByNameIgnoreCase(category.getName()).isPresent()) {
            throw new IllegalArgumentException("A category with this name already exists");
        }
        category.setId(null);
        return categoryRepository.save(category);
    }

    public void deleteCategory(String id) {
        Category c = categoryRepository.findById(id).orElseThrow(() -> new java.util.NoSuchElementException("Category not found"));
        long used = products.countByCategoryIgnoreCase(c.getName());
        if (used > 0) throw com.bapidigital.config.ApiException.conflict(used + (used == 1 ? " product is" : " products are") + " still in this category. Move or delete them first.");
        categoryRepository.deleteById(id);
    }
}
