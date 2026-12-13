package com.bapidigital.service;

import java.util.regex.Pattern;

/** Validates image strings sent by the admin UI (base64 data URLs or http(s) URLs). */
public final class ImageValidator {

    /** ~4 MB of decoded image data per image; keeps documents well under MongoDB's 16 MB limit. */
    public static final int MAX_LENGTH = 5_600_000;

    private static final Pattern DATA_URL =
            Pattern.compile("^data:image/(png|jpe?g|gif|webp);base64,[A-Za-z0-9+/=\\s]+$");
    private static final Pattern HTTP_URL = Pattern.compile("^https?://\\S+$");

    private ImageValidator() {}

    public static void validate(String image) {
        if (image == null || image.isBlank()) {
            throw new IllegalArgumentException("Image is empty");
        }
        if (image.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Image is too large (max about 4 MB)");
        }
        if (!DATA_URL.matcher(image).matches() && !HTTP_URL.matcher(image).matches()) {
            throw new IllegalArgumentException("Image must be a PNG, JPEG, GIF or WebP file");
        }
    }
}
