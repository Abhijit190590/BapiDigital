package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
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
    private final MongoTemplate mongo;

    public ProductService(ProductRepository productRepository, MongoTemplate mongo) {
        this.productRepository = productRepository;
        this.mongo = mongo;
    }

    public Page<Product> getAllProducts(int page, int size) {
        // Clamp paging so a client cannot request the whole collection at once
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100));
        return new PageImpl<>(light(productRepository.findVisible(pageable)), pageable, productRepository.countVisible());
    }

    /** Admin list: every product including hidden ones. */
    public Page<Product> getAllForAdmin(int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 500));
        return new PageImpl<>(light(productRepository.findAllLight(pageable)), pageable, productRepository.count());
    }

    private static List<Product> light(List<Product> list) {
        list.forEach(ImageUrls::light);
        return list;
    }

    /** Moderation: hide or show a product, with a note kept for staff. */
    public Product moderate(String id, boolean hidden, String note) {
        tooLong(note, 500, "Note");
        return change(id, new Update().set("hidden", hidden).set("moderationNote", note));
    }

    /** Changes only the named fields, so stock sold in the same moment is not overwritten. */
    private Product change(String id, Update u) {
        Product p = mongo.findAndModify(Query.query(Criteria.where("_id").is(id)), u.set("updatedAt", LocalDateTime.now()),
                FindAndModifyOptions.options().returnNew(true), Product.class);
        if (p == null) throw new java.util.NoSuchElementException("Product not found");
        return ImageUrls.light(p);
    }

    public Optional<Product> getProductById(String id) {
        return productRepository.findLight(id).filter(p -> !Boolean.TRUE.equals(p.getHidden())).map(ImageUrls::light);
    }

    /** One photo. A hidden product's photo needs the exact address, which only staff get. */
    public org.springframework.http.ResponseEntity<byte[]> image(String id, int index, String version) {
        Query q = Query.query(Criteria.where("_id").is(id));
        q.fields().include("hidden", "updatedAt").slice("images", Math.max(0, index), 1);
        Product p = mongo.findOne(q, Product.class);
        boolean current = p != null && String.valueOf(ImageUrls.version(p.getUpdatedAt())).equals(version);
        if (p == null || index < 0 || p.getImages() == null || p.getImages().isEmpty() || !p.getImages().get(0).startsWith("data:")
                || Boolean.TRUE.equals(p.getHidden()) && !current) throw new java.util.NoSuchElementException("Photo not found");
        return ImageUrls.send(p.getImages().get(0), current);
    }

    public List<Product> getProductsByCategory(String category) {
        return light(productRepository.findVisibleByCategory("^" + java.util.regex.Pattern.quote(category) + "$"));
    }

    public List<Product> searchProducts(String query) {
        // Treat user input as literal text, not a regular expression
        if (query == null || query.isBlank()) return List.of();
        String q = query.trim();
        return light(productRepository.searchProducts(java.util.regex.Pattern.quote(q.substring(0, Math.min(100, q.length())))));
    }

    public List<Product> getRecentProducts() {
        return light(productRepository.findVisible(PageRequest.of(0, 10)));
    }

    public Product createProduct(Product product) {
        validateProduct(product);
        product.setId(null); // never let a create overwrite an existing product
        product.setCreatedAt(LocalDateTime.now());
        product.setUpdatedAt(LocalDateTime.now());
        return ImageUrls.light(productRepository.save(product));
    }

    public Product updateProduct(String id, Product in) {
        Product old = productRepository.findById(id).orElseThrow(() -> new java.util.NoSuchElementException("Product not found with id: " + id));
        if (in.getImages() != null) in.setImages(ImageUrls.restore(in.getImages(), old));
        validateProduct(in);
        Update u = new Update().set("name", in.getName()).set("price", in.getPrice()).set("salePrice", in.getSalePrice())
                .set("description", in.getDescription()).set("category", in.getCategory())
                .set("featured", Boolean.TRUE.equals(in.getFeatured())).set("brand", in.getBrand())
                .set("manufacturer", in.getManufacturer()).set("countryOfOrigin", in.getCountryOfOrigin())
                .set("warranty", in.getWarranty()).set("specifications", in.getSpecifications()).set("hsnCode", in.getHsnCode())
                .set("returnable", !Boolean.FALSE.equals(in.getReturnable()));
        if (in.getImages() != null) u.set("images", in.getImages());
        setStock(id, in.getStock(), in.getStockWas());
        return change(id, u);
    }

    /** The form shows the stock from when it was opened. Units sold since then stay sold. */
    private void setStock(String id, Integer stock, Integer was) {
        if (stock != null && stock.equals(was)) return;
        Query q = Query.query(Criteria.where("_id").is(id));
        Update u = new Update();
        if (stock == null || was == null) u.set("stock", stock);
        else {
            q.addCriteria(Criteria.where("stock").gte(was - stock));
            u.inc("stock", stock - was);
        }
        if (mongo.updateFirst(q, u, Product.class).getMatchedCount() == 0)
            throw ApiException.conflict("The stock changed while you were editing. Reload the page and enter it again.");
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

    static void tooLong(String s, int max, String what) {
        if (s != null && s.length() > max) throw new IllegalArgumentException(what + " is too long (at most " + max + " characters)");
    }

    /** Money has at most 2 decimals and a sensible size. */
    static void checkMoney(Double v, String what) {
        if (v == null) return;
        if (!(Math.abs(v) <= 10_000_000)) throw new IllegalArgumentException(what + " is too high");
        if (Math.abs(v * 100 - Math.rint(v * 100)) > 1e-6) throw new IllegalArgumentException(what + " can have at most 2 decimals");
    }

    private void validateProduct(Product product) {
        if (product.getName() == null || product.getName().isBlank()) {
            throw new IllegalArgumentException("Product name is required");
        }
        tooLong(product.getName(), 200, "Product name");
        tooLong(product.getDescription(), 10_000, "Description");
        tooLong(product.getCategory(), 60, "Category");
        tooLong(product.getBrand(), 200, "Brand");
        tooLong(product.getManufacturer(), 500, "Manufacturer");
        tooLong(product.getCountryOfOrigin(), 100, "Country of origin");
        tooLong(product.getWarranty(), 1000, "Warranty");
        tooLong(product.getSpecifications(), 10_000, "Specifications");
        tooLong(product.getHsnCode(), 20, "HSN code");
        checkMoney(product.getPrice(), "Price");
        checkMoney(product.getSalePrice(), "Sale price");
        if (product.getStock() != null && product.getStock() > 1_000_000) throw new IllegalArgumentException("Stock is too high");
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
            // The database refuses documents over 16 MB
            if (product.getImages().stream().mapToLong(String::length).sum() > 14_000_000)
                throw new IllegalArgumentException("The photos are too large together. Use fewer or smaller photos (about 10 MB in total)");
        }
    }
}
