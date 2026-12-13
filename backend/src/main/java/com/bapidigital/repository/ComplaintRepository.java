package com.bapidigital.repository;

import com.bapidigital.model.Complaint;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ComplaintRepository extends MongoRepository<Complaint, String> {
    Optional<Complaint> findByTicket(String ticket);
    List<Complaint> findByCustomerIdOrderByCreatedAtDesc(String customerId);
    List<Complaint> findAllByOrderByCreatedAtDesc();
    List<Complaint> findByCreatedAtBetween(LocalDateTime from, LocalDateTime to);
    long countByStatusIn(List<String> statuses);
}
