package com.bapidigital.service;

import com.bapidigital.model.AdminConfig;
import com.bapidigital.model.Product;
import com.bapidigital.repository.AdminConfigRepository;
import com.bapidigital.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ValidationTest {

    private static final String PNG = "data:image/png;base64,iVBORw0KGgo=";

    @Test
    void imageValidatorAcceptsImagesAndRejectsOthers() {
        assertDoesNotThrow(() -> ImageValidator.validate(PNG));
        assertDoesNotThrow(() -> ImageValidator.validate("https://example.com/a.jpg"));
        assertThrows(IllegalArgumentException.class, () -> ImageValidator.validate("javascript:alert(1)"));
        assertThrows(IllegalArgumentException.class, () -> ImageValidator.validate("data:text/html;base64,PHNjcmlwdD4="));
        assertThrows(IllegalArgumentException.class, () -> ImageValidator.validate(""));
    }

    private Product product(String name, double price) {
        Product p = new Product();
        p.setName(name);
        p.setPrice(price);
        p.setCategory("Clothes");
        p.setImages(List.of(PNG));
        return p;
    }

    @Test
    void productValidationAndSearchQuoting() {
        ProductRepository repo = mock(ProductRepository.class);
        ProductService service = new ProductService(repo, mock(MongoTemplate.class));

        assertThrows(IllegalArgumentException.class, () -> service.createProduct(product("Shirt", 1e300)));
        assertThrows(IllegalArgumentException.class, () -> service.createProduct(product("Shirt", 99.999)));
        assertThrows(IllegalArgumentException.class, () -> service.createProduct(product("x".repeat(201), 10)));
        assertThrows(IllegalArgumentException.class, () -> service.createProduct(product("", 10)));
        assertThrows(IllegalArgumentException.class, () -> service.createProduct(product("Shirt", 0)));

        // Regex characters are quoted, so "(" cannot break the Mongo query
        service.searchProducts("(");
        verify(repo).searchProducts("\\Q(\\E");

        when(repo.existsById("missing")).thenReturn(false);
        assertThrows(NoSuchElementException.class, () -> service.deleteProduct("missing"));
    }

    @Test
    void updateCanClearImages() {
        ProductRepository repo = mock(ProductRepository.class);
        MongoTemplate mongo = mock(MongoTemplate.class);
        ProductService service = new ProductService(repo, mongo);
        when(repo.findById("1")).thenReturn(Optional.of(product("Shirt", 100)));
        when(mongo.updateFirst(any(), any(Update.class), eq(Product.class))).thenReturn(com.mongodb.client.result.UpdateResult.acknowledged(1, 1L, null));
        when(mongo.findAndModify(any(), any(Update.class), any(), eq(Product.class))).thenReturn(new Product());

        Product update = product("Shirt", 120);
        update.setImages(List.of());
        service.updateProduct("1", update);
        var sent = org.mockito.ArgumentCaptor.forClass(Update.class);
        verify(mongo).findAndModify(any(), sent.capture(), any(), eq(Product.class));
        assertEquals(List.of(), ((org.bson.Document) sent.getValue().getUpdateObject().get("$set")).get("images"));
    }

    @Test
    void whatsappNumberAndColoursAreValidated() {
        AdminConfigRepository repo = mock(AdminConfigRepository.class);
        when(repo.findAll()).thenReturn(List.of(new AdminConfig()));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        AdminConfigService service = new AdminConfigService(repo);

        assertEquals("919876543210", service.updateWhatsAppNumber("+91 98765 43210").getWhatsappNumber());
        assertThrows(IllegalArgumentException.class, () -> service.updateWhatsAppNumber("abc"));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateSiteSettings(Map.of("colorPrimary", "red;}body{display:none")));
    }
}
