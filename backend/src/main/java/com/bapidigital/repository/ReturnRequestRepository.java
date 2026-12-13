package com.bapidigital.repository;

import com.bapidigital.model.ReturnRequest;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ReturnRequestRepository extends MongoRepository<ReturnRequest, String> {
    List<ReturnRequest> findByCustomerIdOrderByCreatedAtDesc(String customerId);
    List<ReturnRequest> findByOrderNumber(String orderNumber);
    Optional<ReturnRequest> findByNumber(String number);
    List<ReturnRequest> findAllByOrderByCreatedAtDesc();
    long countByStatus(String status);
}
