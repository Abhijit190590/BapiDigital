package com.bapidigital.repository;

import com.bapidigital.model.Product;
import com.bapidigital.service.ImageUrls;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends MongoRepository<Product, String> {

    long countByCategoryIgnoreCase(String category);

    // Lists never load the photos; see ImageUrls.LIGHT
    @Aggregation(pipeline = { "{ $sort: { createdAt: -1 } }", ImageUrls.LIGHT })
    List<Product> findAllLight(Pageable pageable);

    @Aggregation(pipeline = { "{ $match: { hidden: { $ne: true } } }", "{ $sort: { createdAt: -1 } }", ImageUrls.LIGHT })
    List<Product> findVisible(Pageable pageable);

    @Aggregation(pipeline = { "{ $match: { hidden: { $ne: true } } }", "{ $sort: { createdAt: -1 } }", "{ $project: { images: 0 } }" })
    List<Product> findVisibleWithoutImages();

    @Query(value = "{ 'hidden': { $ne: true } }", count = true)
    long countVisible();

    @Aggregation(pipeline = { "{ $match: { _id: ?0 } }", ImageUrls.LIGHT })
    Optional<Product> light(Object id);

    /** One product without its photos (hidden ones too). */
    default Optional<Product> findLight(String id) {
        return light(ObjectId.isValid(id) ? new ObjectId(id) : id);
    }

    /** Products in the store whose tracked stock is within the range (both ends included). */
    @Query(value = "{ 'hidden': { $ne: true }, 'stock': { $gte: ?0, $lte: ?1 } }", count = true)
    long countVisibleWithStockBetween(int min, int max);

    @Aggregation(pipeline = { "{ $match: { hidden: { $ne: true }, category: { $regex: ?0, $options: 'i' } } }", "{ $sort: { createdAt: -1 } }", ImageUrls.LIGHT })
    List<Product> findVisibleByCategory(String categoryRegex);

    @Aggregation(pipeline = { "{ $match: { hidden: { $ne: true }, $or: [ { name: { $regex: ?0, $options: 'i' } }, "
            + "{ description: { $regex: ?0, $options: 'i' } }, { category: { $regex: ?0, $options: 'i' } } ] } }", "{ $sort: { createdAt: -1 } }", ImageUrls.LIGHT })
    List<Product> searchProducts(String query);
}
