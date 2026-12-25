package com.bapidigital.controller;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.AdminConfig;
import com.bapidigital.model.Product;
import com.bapidigital.service.AdminConfigService;
import com.bapidigital.service.ProductService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final ProductService productService;
    private final AdminConfigService configService;
    private final com.bapidigital.service.AuditService audit;

    public AdminController(ProductService productService, AdminConfigService configService,
                           com.bapidigital.service.AuditService audit) {
        this.audit = audit;
        this.productService = productService;
        this.configService = configService;
    }

    // ========== Product Management ==========

    @GetMapping("/products")
    public ResponseEntity<?> listProducts(@RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "500") int size) {
        return ResponseEntity.ok(productService.getAllForAdmin(page, size));
    }

    @PutMapping("/products/{id}/moderation")
    public ResponseEntity<Product> moderate(@PathVariable String id, @RequestBody Map<String, Object> body) {
        Product p = productService.moderate(id, Boolean.TRUE.equals(body.get("hidden")), ApiException.text(body, "note"));
        audit.warn(p.getHidden() ? "PRODUCT_HIDDEN" : "PRODUCT_SHOWN", id, ApiException.text(body, "note"));
        return ResponseEntity.ok(p);
    }

    @PostMapping("/products")
    public ResponseEntity<Product> createProduct(@RequestBody Product product) {
        Product saved = productService.createProduct(product);
        audit.info("PRODUCT_CREATED", saved.getId(), saved.getName());
        return ResponseEntity.ok(saved);
    }

    @PutMapping("/products/{id}")
    public ResponseEntity<?> updateProduct(@PathVariable String id, @RequestBody Product product) {
        Product saved = productService.updateProduct(id, product);
        audit.info("PRODUCT_UPDATED", id, saved.getName());
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/products/{id}")
    public ResponseEntity<?> deleteProduct(@PathVariable String id) {
        productService.deleteProduct(id);
        audit.warn("PRODUCT_DELETED", id, null);
        return ResponseEntity.ok(Map.of("message", "Product deleted successfully"));
    }

    // ========== WhatsApp Config ==========

    @PutMapping("/config/whatsapp")
    public ResponseEntity<?> updateWhatsApp(@RequestBody Map<String, String> body) {
        String number = body.get("whatsappNumber");
        String before = configService.getWhatsAppNumber();
        AdminConfig saved = configService.updateWhatsAppNumber(number);
        // Orders and customers go to this number, so a change is worth noticing
        if (!saved.getWhatsappNumber().equals(before)) audit.warn("WHATSAPP_NUMBER_CHANGED", null, "From " + before + " to " + saved.getWhatsappNumber());
        return ResponseEntity.ok(Map.of("whatsappNumber", saved.getWhatsappNumber()));
    }

    // ========== Dashboard Stats ==========

    @GetMapping("/stats")
    public ResponseEntity<?> getStats() {
        long productCount = productService.getProductCount();
        String whatsapp = configService.getWhatsAppNumber();
        return ResponseEntity.ok(Map.of(
                "totalProducts", productCount,
                "outOfStock", productService.getOutOfStockCount(),
                "lowStock", productService.getLowStockCount(),
                "whatsappNumber", whatsapp == null ? "" : whatsapp
        ));
    }
}
