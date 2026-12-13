package com.bapidigital.repository;

import com.bapidigital.model.PolicyDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface PolicyRepository extends MongoRepository<PolicyDocument, String> {
    Optional<PolicyDocument> findFirstByTypeOrderByVersionDesc(String type);
    Optional<PolicyDocument> findByTypeAndVersion(String type, int version);
    List<PolicyDocument> findByTypeOrderByVersionDesc(String type);
}
