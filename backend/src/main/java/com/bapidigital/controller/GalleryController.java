package com.bapidigital.controller;

import com.bapidigital.model.GalleryImage;
import com.bapidigital.service.GalleryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/gallery")
public class GalleryController {

    private final GalleryService galleryService;
    private final com.bapidigital.service.AuditService audit;

    public GalleryController(GalleryService galleryService, com.bapidigital.service.AuditService audit) {
        this.audit = audit;
        this.galleryService = galleryService;
    }

    @GetMapping
    public ResponseEntity<List<GalleryImage>> getGallery() {
        return ResponseEntity.ok(galleryService.getAllImages());
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable String id) {
        return galleryService.image(id);
    }

    @PostMapping("/admin/upload")
    public ResponseEntity<GalleryImage> uploadImage(@RequestBody GalleryImage image) {
        GalleryImage saved = galleryService.uploadImage(image);
        audit.info("GALLERY_PHOTO_ADDED", saved.getId(), saved.getCaption());
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/admin/{id}")
    public ResponseEntity<Void> deleteImage(@PathVariable String id) {
        galleryService.deleteImage(id);
        audit.warn("GALLERY_PHOTO_DELETED", id, null);
        return ResponseEntity.ok().build();
    }
}
