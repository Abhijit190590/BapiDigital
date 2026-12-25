package com.bapidigital.service;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.Product;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Photos are stored inside the documents as text. Sending them inside every product list used so much memory that a few
 * visitors at once could stop the server, so replies carry an address for each photo and browsers fetch (and keep) it.
 */
public final class ImageUrls {

    /** Mongo step that replaces each stored photo with the marker "data:", so the photos never leave the database. */
    public static final String LIGHT = "{ $set: { images: { $cond: [ { $isArray: '$images' }, { $map: { input: '$images', in: "
            + "{ $cond: [ { $eq: [ { $substrBytes: [ '$$this', 0, 5 ] }, 'data:' ] }, 'data:', '$$this' ] } } }, null ] } } }";

    private static final Pattern OURS = Pattern.compile("^(?:https?://[^/]+)?/api/products/([^/]+)/images/(\\d)(?:\\?v=(\\d*))?$");

    private ImageUrls() {}

    static long version(LocalDateTime t) { return t == null ? 0 : t.toInstant(ZoneOffset.UTC).toEpochMilli(); }

    /** Replaces photos stored in the product by their addresses. */
    public static Product light(Product p) {
        if (p == null || p.getImages() == null) return p;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < p.getImages().size(); i++)
            out.add(p.getImages().get(i).startsWith("data:") ? "/api/products/" + p.getId() + "/images/" + i + "?v=" + version(p.getUpdatedAt()) : p.getImages().get(i));
        p.setImages(out);
        return p;
    }

    /** The product form sends back addresses for photos that did not change; this puts the stored photos in their place. */
    static List<String> restore(List<String> sent, Product stored) {
        List<String> out = new ArrayList<>();
        for (String s : sent) {
            Matcher m = s == null ? null : OURS.matcher(s);
            if (m == null || !m.matches()) { out.add(s); continue; }
            int i = Integer.parseInt(m.group(2));
            boolean same = m.group(1).equals(stored.getId()) && String.valueOf(version(stored.getUpdatedAt())).equals(m.group(3));
            if (!same || stored.getImages() == null || i >= stored.getImages().size())
                throw ApiException.conflict("Somebody else changed this product. Reload the page and try again.");
            out.add(stored.getImages().get(i));
        }
        return out;
    }

    /** The photo itself. A browser may keep it for a year when the address names the current version. */
    public static ResponseEntity<byte[]> send(String dataUrl, boolean current) {
        int comma = dataUrl.indexOf(',');
        String type = dataUrl.substring(5, dataUrl.indexOf(';')).replace("image/jpg", "image/jpeg");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(type))
                .cacheControl(current ? CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable() : CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
                .body(Base64.getMimeDecoder().decode(dataUrl.substring(comma + 1)));
    }
}
