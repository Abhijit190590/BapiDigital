package com.bapidigital.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

/** Minimal Razorpay REST client. Keys come from RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET / RAZORPAY_WEBHOOK_SECRET. */
@Component
public class RazorpayClient {

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json = new ObjectMapper();

    public RazorpayClient(@Value("${app.razorpay.key-id:}") String keyId,
                          @Value("${app.razorpay.key-secret:}") String keySecret,
                          @Value("${app.razorpay.webhook-secret:}") String webhookSecret) {
        this.keyId = keyId;
        this.keySecret = keySecret;
        this.webhookSecret = webhookSecret;
    }

    public boolean configured() { return !keyId.isBlank() && !keySecret.isBlank(); }
    public String keyId() { return keyId; }
    public boolean testMode() { return keyId.startsWith("rzp_test_"); }

    /** Creates a Razorpay order; returns its id. Amount in rupees. */
    public String createOrder(double amountRupees, String receipt) {
        long paise = Math.round(amountRupees * 100);
        return post("/v1/orders", Map.of("amount", paise, "currency", "INR", "receipt", receipt)).get("id").asText();
    }

    /** Razorpay answered and said no, so nothing was done (unlike a timeout, where we cannot know). */
    public static class Refused extends IllegalStateException {
        Refused(String message) { super(message); }
    }

    /** Refunds a captured payment; returns the refund id. The same key sent again does not refund twice. */
    public String refund(String paymentId, double amountRupees, String key) {
        return post("/v1/payments/" + paymentId + "/refund", Map.of("amount", Math.round(amountRupees * 100)), "X-Refund-Idempotency", key).get("id").asText();
    }

    /** Checkout callback check: HMAC-SHA256(order_id|payment_id, key secret). */
    public boolean verifyPayment(String orderId, String paymentId, String signature) {
        return configured() && orderId != null && paymentId != null
                && safeEquals(hmac(keySecret, orderId + "|" + paymentId), signature);
    }

    public boolean verifyWebhook(String body, String signature) {
        return !webhookSecret.isBlank() && safeEquals(hmac(webhookSecret, body), signature);
    }

    private JsonNode post(String path, Map<String, Object> body, String... headers) {
        if (!configured()) throw new IllegalArgumentException("Online payment is not set up yet");
        try {
            String auth = Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("https://api.razorpay.com" + path))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Basic " + auth)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            if (headers.length > 0) b.headers(headers);
            HttpResponse<String> res = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 == 4) throw new Refused("Razorpay error " + res.statusCode() + ": " + res.body());
            if (res.statusCode() / 100 != 2) {
                throw new IllegalStateException("Razorpay error " + res.statusCode() + ": " + res.body());
            }
            return json.readTree(res.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Payment gateway interrupted", e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not reach the payment gateway", e);
        }
    }

    static String hmac(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean safeEquals(String a, String b) {
        return b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
