package com.bapidigital.controller;

import com.bapidigital.model.Product;
import com.bapidigital.service.ProductService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    public ResponseEntity<Page<Product>> getAllProducts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(productService.getAllProducts(page, size).map(ProductController::forPublic));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getProductById(@PathVariable String id) {
        return productService.getProductById(id)
                .map(ProductController::forPublic).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/images/{n}")
    public ResponseEntity<byte[]> image(@PathVariable String id, @PathVariable int n, @RequestParam(required = false) String v) {
        return productService.image(id, n, v);
    }

    @GetMapping("/search")
    public ResponseEntity<List<Product>> searchProducts(@RequestParam String q) {
        return ResponseEntity.ok(productService.searchProducts(q).stream().map(ProductController::forPublic).toList());
    }

    @GetMapping("/category/{category}")
    public ResponseEntity<List<Product>> getByCategory(@PathVariable String category) {
        return ResponseEntity.ok(productService.getProductsByCategory(category).stream().map(ProductController::forPublic).toList());
    }

    @GetMapping("/recent")
    public ResponseEntity<List<Product>> getRecentProducts() {
        return ResponseEntity.ok(productService.getRecentProducts().stream().map(ProductController::forPublic).toList());
    }

    /** The note staff write when hiding a product is not for customers. */
    private static Product forPublic(Product p) {
        p.setModerationNote(null);
        return p;
    }
}
