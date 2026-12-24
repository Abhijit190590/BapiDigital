package com.bapidigital.controller;

import com.bapidigital.model.Category;
import com.bapidigital.service.CategoryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {
    private final CategoryService categoryService;
    private final com.bapidigital.service.AuditService audit;

    public CategoryController(CategoryService categoryService, com.bapidigital.service.AuditService audit) {
        this.audit = audit;
        this.categoryService = categoryService;
    }

    @GetMapping
    public ResponseEntity<List<Category>> getAllCategories() {
        return ResponseEntity.ok(categoryService.getAllCategories());
    }

    @PostMapping("/admin")
    public ResponseEntity<Category> createCategory(@RequestBody Category category) {
        Category saved = categoryService.createCategory(category);
        audit.info("CATEGORY_CREATED", saved.getId(), saved.getName());
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/admin/{id}")
    public ResponseEntity<?> deleteCategory(@PathVariable String id) {
        categoryService.deleteCategory(id);
        audit.warn("CATEGORY_DELETED", id, null);
        return ResponseEntity.ok().build();
    }
}
