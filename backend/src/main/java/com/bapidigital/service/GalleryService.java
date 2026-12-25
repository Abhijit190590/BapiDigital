package com.bapidigital.service;

import com.bapidigital.model.GalleryImage;
import com.bapidigital.repository.GalleryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class GalleryService {
    @Autowired
    private GalleryRepository galleryRepository;

    public List<GalleryImage> getAllImages() {
        List<GalleryImage> list = galleryRepository.findAllLight();
        list.forEach(GalleryService::light);
        return list;
    }

    private static GalleryImage light(GalleryImage g) {
        if (g.getImageUrl() != null && g.getImageUrl().startsWith("data:")) g.setImageUrl("/api/gallery/" + g.getId() + "/image");
        return g;
    }

    /** A gallery photo never changes: a new photo gets a new id. */
    public org.springframework.http.ResponseEntity<byte[]> image(String id) {
        return galleryRepository.findById(id).filter(g -> g.getImageUrl().startsWith("data:")).map(g -> ImageUrls.send(g.getImageUrl(), true))
                .orElseThrow(() -> new java.util.NoSuchElementException("Photo not found"));
    }

    public GalleryImage uploadImage(GalleryImage image) {
        ImageValidator.validate(image.getImageUrl());
        if (!image.isPeopleAgreed()) throw new IllegalArgumentException("Confirm that everyone in the photo agreed to be shown");
        ProductService.tooLong(image.getCaption(), 200, "Caption");
        image.setId(null);
        image.setCreatedAt(java.time.LocalDateTime.now());
        return light(galleryRepository.save(image));
    }

    public void deleteImage(String id) {
        if (!galleryRepository.existsById(id)) throw new java.util.NoSuchElementException("Photo not found");
        galleryRepository.deleteById(id);
    }
}
