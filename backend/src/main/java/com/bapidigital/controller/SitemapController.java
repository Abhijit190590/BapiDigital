package com.bapidigital.controller;

import com.bapidigital.model.Product;
import com.bapidigital.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * XML sitemap for search engines. The storefront (Netlify) proxies /sitemap.xml here,
 * so every product page is discoverable. app.site-url must be the public storefront URL.
 */
@RestController
public class SitemapController {

    private static final List<String> STATIC_PAGES = List.of(
            "", "products.html", "about.html", "gallery.html", "feedback.html",
            "privacy.html", "privacy-notice.html", "terms.html", "shipping.html", "grievance.html");

    private final ProductRepository productRepository;
    private final String siteUrl;

    public SitemapController(ProductRepository productRepository,
                             @Value("${app.site-url:}") String siteUrl) {
        this.productRepository = productRepository;
        this.siteUrl = siteUrl.endsWith("/") ? siteUrl : siteUrl + "/";
    }

    @GetMapping(value = {"/sitemap.xml", "/api/sitemap.xml"}, produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> sitemap() {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        for (String page : STATIC_PAGES) {
            url(xml, siteUrl + page, null);
        }
        for (Product p : productRepository.findVisibleWithoutImages()) {
            String lastmod = p.getUpdatedAt() != null ? p.getUpdatedAt().toLocalDate().toString() : null;
            url(xml, siteUrl + "product.html?id=" + URLEncoder.encode(p.getId(), StandardCharsets.UTF_8), lastmod);
        }
        xml.append("</urlset>\n");
        return ResponseEntity.ok(xml.toString());
    }

    private static void url(StringBuilder xml, String loc, String lastmod) {
        xml.append("  <url><loc>").append(loc.replace("&", "&amp;")).append("</loc>");
        if (lastmod != null) xml.append("<lastmod>").append(lastmod).append("</lastmod>");
        xml.append("</url>\n");
    }
}
