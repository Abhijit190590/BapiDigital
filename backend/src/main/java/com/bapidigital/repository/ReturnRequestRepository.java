package com.bapidigital.repository;

import com.bapidigital.model.ReturnRequest;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ReturnRequestRepository extends MongoRepository<ReturnRequest, String> {
    List<ReturnRequest> findByCustomerIdOrderByCreatedAtDesc(String customerId);
}
