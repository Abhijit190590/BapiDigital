package com.bapidigital.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Document(collection = "categories")
public class Category {
    @Id
    private String id;
    @org.springframework.data.mongodb.core.index.Indexed(unique = true)
    private String name;
    private String icon; // Emoji icon
}
