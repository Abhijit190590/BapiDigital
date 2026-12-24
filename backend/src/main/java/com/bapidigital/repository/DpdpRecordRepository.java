package com.bapidigital.repository;

import com.bapidigital.model.DpdpRecord;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface DpdpRecordRepository extends MongoRepository<DpdpRecord, String> {
    
}
