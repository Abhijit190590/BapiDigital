package com.bapidigital.service;

import com.bapidigital.model.Order;
import com.bapidigital.model.Product;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Small rules that need no database. */
class RulesTest {

    @Test
    void invoiceNumbersFollowTheIndianFinancialYear() {
        assertEquals("2627", Counters.financialYear(LocalDate.of(2027, 3, 31)));
        assertEquals("2728", Counters.financialYear(LocalDate.of(2027, 4, 1)));
        assertEquals("9900", Counters.financialYear(LocalDate.of(2099, 12, 1)));
    }

    private static Order paid(double total, String... refunds) {
        Order o = new Order();
        o.setTotal(total);
        for (String s : refunds) {
            Order.Refund r = new Order.Refund();
            r.setAmount(Double.parseDouble(s.split(" ")[0]));
            r.setStatus(s.split(" ")[1]);
            o.getRefunds().add(r);
        }
        OrderService.settle(o);
        return o;
    }

    @Test
    void refundsUnderWayAreNotCountedAsPaidBack() {
        Order o = paid(100, "40 DONE", "30 FAILED");
        assertEquals("REFUND_PENDING", o.getPaymentStatus());
        assertEquals(40, o.getRefundedAmount());
        assertEquals(30, OrderService.refundable(o)); // the failed 30 is still promised
        assertEquals("PARTIALLY_REFUNDED", paid(100, "40 DONE").getPaymentStatus());
        assertEquals("REFUNDED", paid(100, "40 DONE", "60 DONE").getPaymentStatus());
    }

    @Test
    void photosAreSentAsAddressesAndPutBackWhenSaving() {
        Product p = new Product();
        p.setId("abc");
        p.setImages(List.of("data:image/png;base64,AAAA", "https://example.com/b.jpg"));
        Product shown = new Product();
        shown.setId("abc");
        shown.setUpdatedAt(p.getUpdatedAt());
        shown.setImages(p.getImages());
        List<String> urls = ImageUrls.light(shown).getImages();
        assertTrue(urls.get(0).startsWith("/api/products/abc/images/0?v="));
        assertEquals(List.of(p.getImages().get(1), p.getImages().get(0)), ImageUrls.restore(List.of(urls.get(1), "http://localhost:8081" + urls.get(0)), p));
        // Another product's photo, or one from before somebody else changed the photos
        assertThrows(RuntimeException.class, () -> ImageUrls.restore(List.of(urls.get(0).replace("abc", "xyz")), p));
        assertThrows(RuntimeException.class, () -> ImageUrls.restore(List.of("/api/products/abc/images/0?v=1"), p));
    }
}
