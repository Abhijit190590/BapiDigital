package com.bapidigital.repository;

import com.bapidigital.model.GalleryImage;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GalleryRepository extends MongoRepository<GalleryImage, String> {

    /** The list without the stored photos: "data:" stands for a photo that has its own address. */
    @Aggregation(pipeline = "{ $set: { imageUrl: { $cond: [ { $eq: [ { $substrBytes: [ { $ifNull: [ '$imageUrl', '' ] }, 0, 5 ] }, 'data:' ] }, 'data:', '$imageUrl' ] } } }")
    List<GalleryImage> findAllLight();
}
