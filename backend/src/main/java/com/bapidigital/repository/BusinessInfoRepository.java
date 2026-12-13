package com.bapidigital.repository;

import com.bapidigital.model.BusinessInfo;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface BusinessInfoRepository extends MongoRepository<BusinessInfo, String> {
}
