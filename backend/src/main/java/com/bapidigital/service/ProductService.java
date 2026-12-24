package com.bapidigital.service;

import com.bapidigital.model.Product;
import com.bapidigital.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class ProductService {

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public Page<Product> getAllProducts(int page, int size) {
        // Clamp paging so a client cannot request the whole collection at once
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100));
        return productRepository.findVisible(pageable);
    }

    /** Admin list: every product including hidden ones. */
    public Page<Product> getAllForAdmin(int page, int size) {
        return productRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 500)));
    }

    /** Moderation: hide or show a product, with a note kept for staff. */
    public Product moderate(String id, boolean hidden, String note) {
        Product p = productRepository.findById(id).orElseThrow(() -> new java.util.NoSuchElementException("Product not found"));
        p.setHidden(hidden);
        p.setModerationNote(note);
        p.setUpdatedAt(LocalDateTime.now());
        return productRepository.save(p);
    }

    public Optional<Product> getProductById(String id) {
        return productRepository.findById(id).filter(p -> !Boolean.TRUE.equals(p.getHidden()));
    }

    public List<Product> getProductsByCategory(String category) {
        return productRepository.findVisibleByCategory("^" + java.util.regex.Pattern.quote(category) + "$");
    }

    public List<Product> searchProducts(String query) {
        // Treat user input as literal text, not a regular expression
        if (query == null || query.isBlank()) return List.of();
        return productRepository.searchProducts(java.util.regex.Pattern.quote(query.trim()));
    }

    public List<Product> getRecentProducts() {
        return productRepository.findVisible(PageRequest.of(0, 10)).getContent();
    }

    public Product createProduct(Product product) {
        validateProduct(product);
        product.setId(null); // never let a create overwrite an existing product
        product.setCreatedAt(LocalDateTime.now());
        product.setUpdatedAt(LocalDateTime.now());
        return productRepository.save(product);
    }

    public Product updateProduct(String id, Product updatedProduct) {
        validateProduct(updatedProduct);
        return productRepository.findById(id).map(existing -> {
            existing.setName(updatedProduct.getName());
            existing.setPrice(updatedProduct.getPrice());
            existing.setSalePrice(updatedProduct.getSalePrice());
            existing.setStock(updatedProduct.getStock());
            existing.setDescription(updatedProduct.getDescription());
            existing.setCategory(updatedProduct.getCategory());
            existing.setFeatured(Boolean.TRUE.equals(updatedProduct.getFeatured()));
            existing.setBrand(updatedProduct.getBrand());
            existing.setManufacturer(updatedProduct.getManufacturer());
            existing.setCountryOfOrigin(updatedProduct.getCountryOfOrigin());
            existing.setWarranty(updatedProduct.getWarranty());
            existing.setSpecifications(updatedProduct.getSpecifications());
            existing.setHsnCode(updatedProduct.getHsnCode());
            existing.setReturnable(!Boolean.FALSE.equals(updatedProduct.getReturnable()));
            if (updatedProduct.getImages() != null) {
                existing.setImages(updatedProduct.getImages());
            }
            existing.setUpdatedAt(LocalDateTime.now());
            return productRepository.save(existing);
        }).orElseThrow(() -> new java.util.NoSuchElementException("Product not found with id: " + id));
    }

    public void deleteProduct(String id) {
        if (!productRepository.existsById(id)) {
            throw new java.util.NoSuchElementException("Product not found with id: " + id);
        }
        productRepository.deleteById(id);
    }

    public long getProductCount() {
        return productRepository.count();
    }

    public long getOutOfStockCount() {
        return productRepository.countVisibleWithStockBetween(0, 0);
    }

    /** Low stock means 1 to 5 left, as in the store and the admin product list. */
    public long getLowStockCount() {
        return productRepository.countVisibleWithStockBetween(1, 5);
    }

    private void validateProduct(Product product) {
        if (product.getName() == null || product.getName().isBlank()) {
            throw new IllegalArgumentException("Product name is required");
        }
        if (product.getPrice() == null || product.getPrice() <= 0) {
            throw new IllegalArgumentException("A valid positive price is required");
        }
        if (product.getSalePrice() != null
                && (product.getSalePrice() <= 0 || product.getSalePrice() >= product.getPrice())) {
            throw new IllegalArgumentException("Sale price must be more than 0 and lower than the regular price");
        }
        if (product.getStock() != null && product.getStock() < 0) {
            throw new IllegalArgumentException("Stock cannot be negative");
        }
        if (product.getCategory() == null || product.getCategory().isBlank()) {
            throw new IllegalArgumentException("Product category is required");
        }
        if (product.getImages() != null) {
            if (product.getImages().size() > 5) {
                throw new IllegalArgumentException("A product can have at most 5 images");
            }
            for (String img : product.getImages()) {
                ImageValidator.validate(img);
            }
        }
    }
}
