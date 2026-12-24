package com.bapidigital.repository;

import com.bapidigital.model.Breach;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface BreachRepository extends MongoRepository<Breach, String> {
    java.util.List<Breach> findAllByOrderByCreatedAtDesc();
}
