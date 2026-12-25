package com.bapidigital;

import com.bapidigital.config.ApiException;
import com.bapidigital.model.*;
import com.bapidigital.repository.*;
import com.bapidigital.service.*;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Orders, payments, stock and returns against a real database, many at once. Runs only when TEST_MONGODB_URI is set, e.g.
 * TEST_MONGODB_URI=mongodb://localhost:27017 mvn test. Uses (and removes) a database of its own; Razorpay is replaced.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfEnvironmentVariable(named = "TEST_MONGODB_URI", matches = "mongodb.*")
class OrderFlowTest {

    private static final String DB = "bapidigital_autotest_" + Long.toHexString(System.nanoTime());

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry r) {
        r.add("spring.mongodb.uri", () -> System.getenv("TEST_MONGODB_URI"));
        r.add("spring.mongodb.database", () -> DB);
        r.add("app.jwt.secret", () -> "only-for-tests-only-for-tests-only-for-tests");
    }

    @Autowired OrderService orders;
    @Autowired ReturnService returns;
    @Autowired ProductService products;
    @Autowired LegalService legal;
    @Autowired CustomerRepository customers;
    @Autowired OrderRepository orderRepo;
    @Autowired CategoryService categories;
    @Autowired MongoTemplate mongo;
    @MockitoBean RazorpayClient razorpay;
    private static MongoTemplate last;
    private String customer;

    @BeforeEach
    void setUp() {
        last = mongo;
        assertTrue(mongo.getDb().getName().startsWith("bapidigital_autotest_"));
        when(razorpay.configured()).thenReturn(true);
        when(razorpay.verifyWebhook(any(), any())).thenReturn(true);
        when(razorpay.createOrder(anyDouble(), any())).thenAnswer(i -> "rzp_" + UUID.randomUUID());
        when(razorpay.refund(any(), anyDouble(), any())).thenAnswer(i -> "rfnd_" + UUID.randomUUID());
        BusinessInfo b = legal.info();
        b.setCodEnabled(true);
        b.setShippingFee(0.0);
        legal.updateInfo(b, "test");
        customer = newCustomer();
    }

    @AfterAll
    static void removeDatabase() { if (last != null) last.getDb().drop(); }

    private String newCustomer() {
        Customer c = new Customer();
        c.setName("Test");
        c.setEmail(UUID.randomUUID() + "@example.test");
        return customers.save(c).getId();
    }

    private Product product(Integer stock, double price) {
        Product p = new Product();
        p.setName("Print");
        p.setPrice(price);
        p.setStock(stock);
        p.setCategory("Prints");
        p.setImages(List.of("data:image/png;base64,iVBORw0KGgo="));
        return products.createProduct(p);
    }

    private OrderService.PlaceRequest request(Product p, int n, String pay, String id, Double total) {
        return new OrderService.PlaceRequest(List.of(new OrderService.LineRequest(p.getId(), n)), "PICKUP", null, pay, null, true, id, total);
    }

    private Order buy(Product p, int n, String pay) { return orders.place(customer, request(p, n, pay, null, null)); }

    private Order paid(Product p, int n) {
        Order o = buy(p, n, "ONLINE");
        return orders.markPaid(o.getOrderNumber(), "pay_" + UUID.randomUUID(), "test");
    }

    private Order collected(Product p, int n) {
        Order o = paid(p, n);
        for (String s : List.of("CONFIRMED", "PACKED", "READY_FOR_PICKUP", "PICKED_UP")) o = orders.updateStatus(o.getOrderNumber(), s, null, null, null, "test");
        return o;
    }

    private int stock(Product p) { return products.getProductById(p.getId()).orElseThrow().getStock(); }

    /** Runs the task n times at once; returns how many succeeded. */
    private int together(int n, Callable<?> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> all = new ArrayList<>();
        for (int i = 0; i < n; i++) all.add(pool.submit(() -> {
            go.await();
            try { task.call(); return true; } catch (RuntimeException e) { return false; }
        }));
        go.countDown();
        int ok = 0;
        for (Future<Boolean> f : all) if (f.get(30, TimeUnit.SECONDS)) ok++;
        pool.shutdown();
        return ok;
    }

    @Test
    void lastItemIsSoldOnce() throws Exception {
        Product p = product(1, 10);
        assertEquals(1, together(8, () -> buy(p, 1, "COD")));
        assertEquals(0, stock(p));
    }

    @Test
    void sameCheckoutTwiceIsOneOrder() throws Exception {
        Product p = product(10, 10);
        Set<String> numbers = ConcurrentHashMap.newKeySet();
        together(6, () -> numbers.add(orders.place(customer, request(p, 1, "COD", "checkout-12345", 10.0)).getOrderNumber()));
        assertEquals(1, numbers.size());
        assertEquals(9, stock(p));
    }

    @Test
    void changedPriceAndHugeQuantityAreRefused() {
        Product p = product(null, 10);
        assertThrows(ApiException.class, () -> orders.place(customer, request(p, 1, "COD", null, 9.0)));
        var line = new OrderService.LineRequest(p.getId(), 15);
        assertThrows(IllegalArgumentException.class, () -> orders.place(customer, new OrderService.PlaceRequest(List.of(line, line), "PICKUP", null, "COD", null, true, null, null)));
    }

    @Test
    void unpaidOrdersAreLimited() {
        Product p = product(null, 10);
        for (int i = 0; i < 10; i++) buy(p, 1, "COD");
        assertThrows(ApiException.class, () -> buy(p, 1, "COD"));
    }

    @Test
    void cancellingManyTimesRefundsAndRestocksOnce() throws Exception {
        Product p = product(5, 10);
        Order o = paid(p, 2);
        together(6, () -> orders.cancelByCustomer(customer, o.getOrderNumber(), null));
        assertEquals(5, stock(p));
        assertEquals("REFUNDED", orders.get(o.getOrderNumber()).getPaymentStatus());
        verify(razorpay, times(1)).refund(eq(o.getRazorpayPaymentId()), eq(20.0), any());
    }

    @Test
    void failedRefundIsKeptAndCanBeRetriedWithTheSameKey() {
        Product p = product(5, 10);
        Order o = paid(p, 1);
        doThrow(new IllegalStateException("timeout")).when(razorpay).refund(any(), anyDouble(), any());
        Order after = orders.cancelByCustomer(customer, o.getOrderNumber(), null);
        assertEquals("CANCELLED", after.getStatus());
        assertEquals("REFUND_PENDING", after.getPaymentStatus());
        assertEquals(0, after.getRefundedAmount());
        String key = after.getRefunds().get(0).getKey();
        doReturn("rfnd_1").when(razorpay).refund(any(), anyDouble(), any());
        assertEquals("REFUNDED", orders.retryRefunds(o.getOrderNumber()).getPaymentStatus());
        verify(razorpay, times(2)).refund(any(), anyDouble(), eq(key));
        assertThrows(IllegalArgumentException.class, () -> orders.retryRefunds(o.getOrderNumber()));
    }

    @Test
    void repeatedPaymentMessageDoesNotUndoARefund() {
        Order o = paid(product(5, 10), 1);
        orders.cancelByCustomer(customer, o.getOrderNumber(), null);
        orders.markPaid(o.getOrderNumber(), o.getRazorpayPaymentId(), "webhook");
        assertEquals("REFUNDED", orders.get(o.getOrderNumber()).getPaymentStatus());
    }

    private void hook(String event, String kind, String entity) {
        orders.webhook("{\"event\":\"" + event + "\",\"payload\":{\"" + kind + "\":{\"entity\":" + entity + "}}}", "ok");
    }

    @Test
    void webhooks() {
        Order o = buy(product(5, 10), 1, "ONLINE");
        String pay = "{\"id\":\"pay_w" + o.getId() + "\",\"order_id\":\"" + o.getRazorpayOrderId() + "\",\"currency\":\"INR\",\"amount\":";
        hook("payment.failed", "payment", pay + "1000}");
        assertEquals("FAILED", orders.get(o.getOrderNumber()).getPaymentStatus());
        hook("payment.captured", "payment", pay + "100}"); // 1 rupee for a 10 rupee order
        assertEquals("FAILED", orders.get(o.getOrderNumber()).getPaymentStatus());
        hook("payment.captured", "payment", pay + "1000}");
        assertEquals("PLACED", orders.get(o.getOrderNumber()).getStatus());
        for (int i = 0; i < 2; i++) hook("refund.processed", "refund", "{\"id\":\"rfnd_dash\",\"payment_id\":\"pay_w" + o.getId() + "\",\"amount\":400}");
        assertEquals(4.0, orders.get(o.getOrderNumber()).getRefundedAmount());
        assertEquals("PARTIALLY_REFUNDED", orders.get(o.getOrderNumber()).getPaymentStatus());
    }

    @Test
    void moneyForACancelledOrderGoesBack() {
        Order o = buy(product(5, 10), 1, "ONLINE");
        orders.cancelByCustomer(customer, o.getOrderNumber(), null);
        assertEquals("REFUNDED", orders.markPaid(o.getOrderNumber(), "pay_late", "webhook").getPaymentStatus());
    }

    @Test
    void unpaidOrderExpiresAndReturnsStock() {
        Product p = product(5, 10);
        Order o = buy(p, 2, "ONLINE");
        o.setCreatedAt(LocalDateTime.now().minusMinutes(45));
        orderRepo.save(o);
        orders.expireUnpaid();
        assertEquals("CANCELLED", orders.get(o.getOrderNumber()).getStatus());
        assertEquals(5, stock(p));
    }

    @Test
    void undeliveredOrderCanComeBack() {
        Product p = product(5, 10);
        Customer.Address a = new Customer.Address();
        a.setName("Test"); a.setLine1("1 Road"); a.setCity("Puri"); a.setState("Odisha"); a.setPincode("752001");
        Order o = orders.place(customer, new OrderService.PlaceRequest(List.of(new OrderService.LineRequest(p.getId(), 2)), "DELIVERY", a, "COD", null, true, null, null));
        for (String s : List.of("CONFIRMED", "PACKED", "SHIPPED", "RETURNED_TO_STORE", "CANCELLED")) orders.updateStatus(o.getOrderNumber(), s, null, null, null, "test");
        assertEquals(5, stock(p));
    }

    @Test
    void invoiceNumbersAreUnique() throws Exception {
        List<String> numbers = Collections.synchronizedList(new ArrayList<>());
        Queue<String> open = new ConcurrentLinkedQueue<>();
        Product p = product(null, 10);
        for (int i = 0; i < 8; i++) open.add(buy(p, 1, "COD").getOrderNumber());
        together(8, () -> numbers.add(orders.updateStatus(open.remove(), "CONFIRMED", null, null, null, "test").getInvoiceNumber()));
        assertEquals(8, new HashSet<>(numbers).size());
        assertTrue(numbers.stream().allMatch(n -> n.length() <= 16), numbers.toString());
    }

    @Test
    void itemsAreReturnedAndRefundedOnce() throws Exception {
        Product p = product(5, 10);
        Order o = collected(p, 2);
        var twice = List.of(new ReturnService.ItemRequest(p.getId(), 2), new ReturnService.ItemRequest(p.getId(), 2));
        assertThrows(IllegalArgumentException.class, () -> returns.create(customer, new ReturnService.CreateRequest(o.getOrderNumber(), "RETURN", twice, "DAMAGED", null)));
        assertThrows(IllegalArgumentException.class, () -> returns.create(customer, new ReturnService.CreateRequest(o.getOrderNumber(), "RETURN", Collections.singletonList(null), "DAMAGED", null)));
        List<ReturnRequest> made = Collections.synchronizedList(new ArrayList<>());
        var all = new ReturnService.CreateRequest(o.getOrderNumber(), "RETURN", twice.subList(0, 1), "DAMAGED", null);
        together(5, () -> made.add(returns.create(customer, all)));
        assertEquals(1, made.size());
        String n = made.get(0).getNumber();
        returns.update(n, "APPROVED", null, null, "test");
        returns.update(n, "RECEIVED", null, null, "test");
        together(5, () -> returns.update(n, "REFUNDED", null, null, "test"));
        verify(razorpay, times(1)).refund(eq(o.getRazorpayPaymentId()), eq(20.0), any());
        assertEquals("REFUNDED", orders.get(o.getOrderNumber()).getPaymentStatus());
    }

    @Test
    void refusedReturnCanBeAskedAgain() {
        Product p = product(5, 10);
        Order o = collected(p, 1);
        var ask = new ReturnService.CreateRequest(o.getOrderNumber(), "RETURN", List.of(new ReturnService.ItemRequest(p.getId(), 1)), "OTHER", null);
        returns.update(returns.create(customer, ask).getNumber(), "REJECTED", "Send a photo", null, "test");
        assertDoesNotThrow(() -> returns.create(customer, ask));
    }

    @Test
    void laterNotesDoNotExtendTheReturnWindow() {
        Product p = product(5, 10);
        Order o = collected(p, 1);
        o = orders.get(o.getOrderNumber());
        o.getHistory().stream().filter(h -> "PICKED_UP".equals(h.getStatus())).forEach(h -> h.setAt(LocalDateTime.now().minusDays(30)));
        Order.StatusEvent note = new Order.StatusEvent();
        note.setStatus("PICKED_UP");
        note.setNote("later note");
        o.getHistory().add(note);
        orderRepo.save(o);
        String n = o.getOrderNumber();
        assertThrows(IllegalArgumentException.class, () -> returns.create(customer, new ReturnService.CreateRequest(n, "RETURN",
                List.of(new ReturnService.ItemRequest(p.getId(), 1)), "OTHER", null)));
    }

    @Test
    void editingAProductKeepsSoldUnitsAndPhotos() {
        Product p = product(10, 10);
        buy(p, 3, "COD");
        Product form = products.getAllForAdmin(0, 500).getContent().stream().filter(x -> x.getId().equals(p.getId())).findFirst().orElseThrow();
        form.setStockWas(10);
        form.setStock(12); // opened at 10, two more arrived
        assertTrue(form.getImages().get(0).startsWith("/api/products/"));
        assertEquals(9, products.updateProduct(p.getId(), form).getStock());
        assertEquals("data:image/png;base64,iVBORw0KGgo=", mongo.findById(p.getId(), Product.class).getImages().get(0));
        assertEquals(200, products.image(p.getId(), 0, null).getStatusCode().value());
        products.moderate(p.getId(), true, "x");
        assertThrows(NoSuchElementException.class, () -> products.image(p.getId(), 0, null));
    }

    @Test
    void uniqueRulesAreEnforcedByTheDatabase() {
        Customer a = customers.findById(customer).orElseThrow(), b = new Customer();
        b.setEmail(a.getEmail());
        assertThrows(org.springframework.dao.DuplicateKeyException.class, () -> customers.save(b));
        Category c = new Category();
        c.setName("Prints");
        c = categories.createCategory(c);
        product(1, 10);
        String id = c.getId();
        assertThrows(ApiException.class, () -> categories.deleteCategory(id));
        assertThrows(NoSuchElementException.class, () -> categories.deleteCategory("000000000000000000000000"));
    }
}
