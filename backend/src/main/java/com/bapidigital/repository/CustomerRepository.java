package com.bapidigital.repository;

import com.bapidigital.model.Customer;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends MongoRepository<Customer, String> {
    Optional<Customer> findByEmail(String email);
    List<Customer> findByDeletionRequestedAtBefore(LocalDateTime time);
    List<Customer> findByDeletionRequestedAtNotNull();
    long countByCreatedAtAfter(LocalDateTime time);
}
