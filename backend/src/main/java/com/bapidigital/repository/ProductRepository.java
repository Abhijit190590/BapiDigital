package com.bapidigital.repository;

import com.bapidigital.model.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import java.util.List;

public interface ProductRepository extends MongoRepository<Product, String> {

    List<Product> findByCategoryIgnoreCase(String category);

    Page<Product> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /** Products in the store whose tracked stock is within the range (both ends included). */
    @Query(value = "{ 'hidden': { $ne: true }, 'stock': { $gte: ?0, $lte: ?1 } }", count = true)
    long countVisibleWithStockBetween(int min, int max);

    @Query(value = "{ 'hidden': { $ne: true } }", sort = "{ 'createdAt': -1 }")
    Page<Product> findVisible(Pageable pageable);

    @Query("{ 'hidden': { $ne: true }, 'category': { $regex: ?0, $options: 'i' } }")
    List<Product> findVisibleByCategory(String categoryRegex);

    @Query("{ 'hidden': { $ne: true }, $or: [ " +
           "{ 'name': { $regex: ?0, $options: 'i' } }, " +
           "{ 'description': { $regex: ?0, $options: 'i' } }, " +
           "{ 'category': { $regex: ?0, $options: 'i' } } " +
           "] }")
    List<Product> searchProducts(String query);
}
