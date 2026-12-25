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

import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Orders and stock against a real database, many at once. Runs only when TEST_MONGODB_URI is set, e.g.
 * TEST_MONGODB_URI=mongodb://localhost:27017 mvn test. Uses (and removes) a database of its own.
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
    @Autowired ProductService products;
    @Autowired CustomerRepository customers;
    @Autowired OrderRepository orderRepo;
    @Autowired CategoryService categories;
    @Autowired MongoTemplate mongo;
    private static MongoTemplate last;
    private String customer;

    @BeforeEach
    void setUp() {
        last = mongo;
        assertTrue(mongo.getDb().getName().startsWith("bapidigital_autotest_"));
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
        return new OrderService.PlaceRequest(List.of(new OrderService.LineRequest(p.getId(), n)), pay, null, true, id, total);
    }

    private Order buy(Product p, int n, String pay) { return orders.place(customer, request(p, n, pay, null, null)); }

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
        assertEquals(1, together(8, () -> buy(p, 1, "STORE")));
        assertEquals(0, stock(p));
    }

    @Test
    void sameCheckoutTwiceIsOneOrder() throws Exception {
        Product p = product(10, 10);
        Set<String> numbers = ConcurrentHashMap.newKeySet();
        together(6, () -> numbers.add(orders.place(customer, request(p, 1, "STORE", "checkout-12345", 10.0)).getOrderNumber()));
        assertEquals(1, numbers.size());
        assertEquals(9, stock(p));
    }

    @Test
    void changedPriceAndHugeQuantityAreRefused() {
        Product p = product(null, 10);
        assertThrows(ApiException.class, () -> orders.place(customer, request(p, 1, "STORE", null, 9.0)));
        var line = new OrderService.LineRequest(p.getId(), 15);
        assertThrows(IllegalArgumentException.class, () -> orders.place(customer, new OrderService.PlaceRequest(List.of(line, line), "STORE", null, true, null, null)));
    }

    @Test
    void unpaidOrdersAreLimited() {
        Product p = product(null, 10);
        for (int i = 0; i < 10; i++) buy(p, 1, "STORE");
        assertThrows(ApiException.class, () -> buy(p, 1, "STORE"));
    }

    @Test
    void cancellingManyTimesRestocksOnce() throws Exception {
        Product p = product(5, 10);
        Order o = buy(p, 2, "STORE");
        together(6, () -> orders.cancelByCustomer(customer, o.getOrderNumber(), null));
        assertEquals("CANCELLED", orders.get(o.getOrderNumber()).getStatus());
        assertEquals(5, stock(p));
    }

    @Test
    void ordersAreCollectedAndPaidAtTheStore() {
        Product p = product(5, 10);
        for (String gone : List.of("ONLINE", "COD")) assertThrows(IllegalArgumentException.class, () -> buy(p, 1, gone));
        Order o = buy(p, 2, "STORE");
        String n = o.getOrderNumber();
        assertEquals("PICKUP", o.getFulfilment());
        assertEquals(20, o.getTotal());
        for (String s : List.of("CONFIRMED", "PACKED")) orders.updateStatus(n, s, null, null, null, "test");
        assertThrows(IllegalArgumentException.class, () -> orders.updateStatus(n, "SHIPPED", null, null, null, "test"));
        orders.updateStatus(n, "READY_FOR_PICKUP", null, null, null, "test");
        assertEquals("PENDING", orders.get(n).getPaymentStatus());
        assertEquals("PAID", orders.updateStatus(n, "PICKED_UP", null, null, null, "test").getPaymentStatus());
    }

    @Test
    void deliveryOrderFromBeforeCanStillBeFinished() {
        Product p = product(5, 10);
        Order o = buy(p, 2, "WHATSAPP");
        o.setFulfilment("DELIVERY");
        orderRepo.save(o);
        for (String s : List.of("CONFIRMED", "PACKED", "SHIPPED", "RETURNED_TO_STORE", "CANCELLED")) orders.updateStatus(o.getOrderNumber(), s, null, null, null, "test");
        assertEquals(5, stock(p));
    }

    @Test
    void invoiceNumbersAreUnique() throws Exception {
        List<String> numbers = Collections.synchronizedList(new ArrayList<>());
        Queue<String> open = new ConcurrentLinkedQueue<>();
        Product p = product(null, 10);
        for (int i = 0; i < 8; i++) open.add(buy(p, 1, "STORE").getOrderNumber());
        together(8, () -> numbers.add(orders.updateStatus(open.remove(), "CONFIRMED", null, null, null, "test").getInvoiceNumber()));
        assertEquals(8, new HashSet<>(numbers).size());
        assertTrue(numbers.stream().allMatch(n -> n.length() <= 16), numbers.toString());
    }

    @Test
    void editingAProductKeepsSoldUnitsAndPhotos() {
        Product p = product(10, 10);
        buy(p, 3, "STORE");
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
