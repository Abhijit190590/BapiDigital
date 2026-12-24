package com.bapidigital.repository;

import com.bapidigital.model.ClosedAccount;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ClosedAccountRepository extends MongoRepository<ClosedAccount, String> {
    java.util.List<ClosedAccount> findByEraseAfterBefore(java.time.LocalDateTime time);
}
