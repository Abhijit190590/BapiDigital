package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Document(collection = "products")
@org.springframework.data.mongodb.core.index.CompoundIndex(name = "created", def = "{'createdAt': -1}")
public class Product {

    @Id
    private String id;

    private String name;

    private Double price;

    /** Optional discounted price; must be lower than price. Null = no sale. */
    private Double salePrice;

    /** Units in stock. Null = not tracked (always available); 0 = out of stock. */
    private Integer stock;
    /** Only sent by the product form: the stock it was opened with, so units sold meanwhile are not put back. */
    @org.springframework.data.annotation.Transient
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private Integer stockWas;

    private String description;

    private List<String> images; // Base64 encoded or URLs

    private String category; // name of a Category created in the admin

    /** Shown in the home page "Featured" section when true. */
    private Boolean featured = false;

    // ----- Mandatory disclosures (Consumer Protection (E-Commerce) Rules / Legal Metrology) -----
    private String brand;
    private String manufacturer;      // name and address of manufacturer / importer / packer
    private String countryOfOrigin;
    private String warranty;          // e.g. "1 year manufacturer warranty"
    private String specifications;    // size, weight, material, contents, etc.
    private String hsnCode;
    /** Whether the product can be returned; false for e.g. custom-printed photos. */
    private Boolean returnable = true;

    // ----- Moderation -----
    /** Hidden products are not shown in the store and cannot be ordered. */
    private Boolean hidden = false;
    private String moderationNote;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    public Product() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }
}
