package com.bapidigital.config;

import com.bapidigital.service.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexDefinition;
import org.springframework.data.mongodb.core.index.IndexResolver;
import org.springframework.stereotype.Component;

/**
 * Creates the indexes named in the model classes. Spring does not do this by itself, so "unique" was not enforced:
 * two people could register the same email in the same moment. If old data already breaks a rule, the store
 * still starts and the problem is recorded, because a store that does not open is worse.
 */
@Component
@Order(0)
public class Indexes implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(Indexes.class);
    private final MongoTemplate mongo;
    private final AuditService audit;

    public Indexes(MongoTemplate mongo, AuditService audit) { this.mongo = mongo; this.audit = audit; }

    @Override
    public void run(String... args) {
        var context = mongo.getConverter().getMappingContext();
        IndexResolver resolver = IndexResolver.create(context);
        for (var entity : context.getPersistentEntities()) {
            if (!entity.isAnnotationPresent(org.springframework.data.mongodb.core.mapping.Document.class)) continue;
            for (IndexDefinition index : resolver.resolveIndexFor(entity.getTypeInformation())) {
                try {
                    mongo.indexOps(entity.getType()).createIndex(index);
                } catch (DataAccessException e) {
                    // The database's own message quotes the duplicate value, which can be a customer's email, so it stays out of the log.
                    log.error("Index {} on {} was not created ({})", index.getIndexKeys().toJson(), entity.getType().getSimpleName(), e.getClass().getSimpleName());
                    audit.recordAs("ALERT", "system", "INDEX_NOT_CREATED", entity.getType().getSimpleName() + " " + index.getIndexKeys().toJson());
                }
            }
        }
    }
}
