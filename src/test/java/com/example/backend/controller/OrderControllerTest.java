
package com.example.backend.controller;

import com.example.backend.entity.*;
import com.example.backend.repository.*;
import com.example.backend.security.JwtService;
import com.example.backend.service.WalletService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private WalletTransactionRepository walletTransactionRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private WalletService walletService;

    @Autowired
    private JwtService jwtService;

    private String uniqueEmail() {
        return "order-test-" + UUID.randomUUID() + "@example.com";
    }

    private User createUser(BigDecimal legacyCredit) {
        return createUser(legacyCredit, UserStatus.APPROVED);
    }

    private User createUser(BigDecimal legacyCredit, UserStatus status) {

        User user = new User();

        user.setFullName("Order Test Customer");
        user.setEmail(uniqueEmail());
        user.setPhone("+93700" + UUID.randomUUID()
                .toString().replace("-", "").substring(0, 7));
        user.setPassword("test-password-hash");
        user.setRole(Role.USER);
        user.setStatus(status);
        user.setCredit(legacyCredit);
        user.setReservedCredit(BigDecimal.ZERO);

        return userRepository.saveAndFlush(user);
    }

    private User createAdmin() {

        User admin = new User();

        admin.setFullName("Order Test Administrator");
        admin.setEmail(uniqueEmail());
        admin.setPhone("+93700" + UUID.randomUUID()
                .toString().replace("-", "").substring(0, 7));
        admin.setPassword("test-admin-password-hash");
        admin.setRole(Role.ADMIN);
        admin.setStatus(UserStatus.APPROVED);

        return userRepository.saveAndFlush(admin);
    }

    private void fundWallet(
            User user,
            PaymentCurrency currency,
            BigDecimal amount) {

        walletService.deposit(
                user.getId(),
                currency,
                amount,
                "Test wallet funding",
                "TEST_FUNDING",
                user.getId() + "-" + currency.name());
    }

    private Wallet getWallet(User user, PaymentCurrency currency) {
        return walletRepository
                .findByUserIdAndCurrency(user.getId(), currency)
                .orElseThrow();
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name());
    }

    private Product createProduct(
            BigDecimal price,
            int stock,
            boolean available) {

        return createProduct(price, stock, available, PaymentCurrency.AFN);
    }

    private Product createProduct(
            BigDecimal price,
            int stock,
            boolean available,
            PaymentCurrency currency) {

        Category category = new Category();

        category.setName(Map.of(
                "en", "Test Category",
                "fa", "دسته آزمایشی",
                "ps", "ازمایښتي کټګوري"));

        category.setDescription(Map.of(
                "en", "Category for order controller tests",
                "fa", "توضیحات دسته آزمایشی",
                "ps", "د ازمایښتي کټګورۍ تشریح"));

        category.setDisplayOrder(1);
        category.setActive(true);

        category = categoryRepository.saveAndFlush(category);

        Product product = new Product();

        product.setName(Map.of(
                "en", "Test Product",
                "fa", "محصول آزمایشی",
                "ps", "ازمایښتي محصول"));

        product.setDescription(Map.of(
                "en", "Product for order controller tests",
                "fa", "توضیحات محصول آزمایشی",
                "ps", "د ازمایښتي محصول تشریح"));

        product.setCategory(category);
        product.setPrice(price);
        product.setCurrency(currency);
        product.setStock(stock);
        product.setAvailable(available);
        product.setFeatured(false);

        return productRepository.saveAndFlush(product);
    }

    private String orderJson(Long productId, int quantity) {
        return """
                {
                    "items": [
                        {
                            "productId": %d,
                            "quantity": %d
                        }
                    ]
                }
                """.formatted(productId, quantity);
    }

    private Order createOrderThroughApi(
            User customer,
            Product product,
            int quantity) throws Exception {

        fundWallet(customer, product.getCurrency(), new BigDecimal("100.00"));

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), quantity)))
                .andExpect(status().isCreated());

        return orderRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId())
                .get(0);
    }

    private void updateOrderStatus(
            User admin,
            Long orderId,
            String status) throws Exception {

        mockMvc.perform(patch("/api/admin/orders/" + orderId + "/status")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "status": "%s",
                                    "note": "Test order review"
                                }
                                """.formatted(status)))
                .andExpect(status().isOk());
    }

    // 1. Approved customer can place an order using a wallet.
    @Test
    void approvedCustomerShouldPlaceOrderSuccessfully() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));
        fundWallet(customer, PaymentCurrency.AFN, new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(String.valueOf(customer.getId())))
                .andExpect(jsonPath("$.total").value(20.00))
                .andExpect(jsonPath("$.totalsByCurrency.AFN").value(20.00))
                .andExpect(jsonPath("$.status").value("pending"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].currency").value("AFN"))
                .andExpect(jsonPath("$.timeline.length()").value(1))
                .andExpect(jsonPath("$.timeline[0].status").value("pending"));

        Wallet wallet = getWallet(customer, PaymentCurrency.AFN);

        assertEquals(0, new BigDecimal("100.00").compareTo(wallet.getBalance()));
        assertEquals(0, new BigDecimal("20.00").compareTo(wallet.getReservedBalance()));
        assertEquals(0, new BigDecimal("80.00").compareTo(wallet.getAvailableBalance()));

        User unchanged = userRepository.findById(customer.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("100.00").compareTo(unchanged.getCredit()));
        assertEquals(0, BigDecimal.ZERO.compareTo(unchanged.getReservedCredit()));

        assertEquals(8, productRepository.findById(product.getId()).orElseThrow().getStock());

        WalletTransaction reserve = walletTransactionRepository
                .findByWalletIdOrderByCreatedAtDesc(wallet.getId())
                .stream()
                .filter(t -> t.getType() == WalletTransactionType.RESERVE)
                .findFirst()
                .orElseThrow();

        assertEquals(new BigDecimal("20.00"), reserve.getAmount());
        assertEquals("ORDER", reserve.getReferenceType());

        assertEquals(1, orderRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).size());

        assertEquals(1, notificationRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).size());
    }

    // 2. Duplicate product lines are merged.
    @Test
    void duplicateProductLinesShouldBeMerged() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));
        fundWallet(customer, PaymentCurrency.AFN, new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {"productId": %d, "quantity": 1},
                                        {"productId": %d, "quantity": 2}
                                    ]
                                }
                                """.formatted(product.getId(), product.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value(30.00))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].quantity").value(3));

        assertEquals(7, productRepository.findById(product.getId())
                .orElseThrow().getStock());

        assertEquals(0, new BigDecimal("30.00").compareTo(
                getWallet(customer, PaymentCurrency.AFN).getReservedBalance()));
    }

    // 3. Mixed currencies are reserved independently.
    @Test
    void mixedCurrencyOrderShouldKeepSeparateTotalsAndReservations() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));

        fundWallet(customer, PaymentCurrency.AFN, new BigDecimal("100.00"));
        fundWallet(customer, PaymentCurrency.USD, new BigDecimal("50.00"));

        Product afnProduct = createProduct(
                new BigDecimal("100.00"), 10, true, PaymentCurrency.AFN);

        Product usdProduct = createProduct(
                new BigDecimal("5.00"), 10, true, PaymentCurrency.USD);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {"productId": %d, "quantity": 1},
                                        {"productId": %d, "quantity": 2}
                                    ]
                                }
                                """.formatted(afnProduct.getId(), usdProduct.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").doesNotExist())
                .andExpect(jsonPath("$.totalsByCurrency.AFN").value(100.00))
                .andExpect(jsonPath("$.totalsByCurrency.USD").value(10.00))
                .andExpect(jsonPath("$.items.length()").value(2));

        assertEquals(0, new BigDecimal("100.00").compareTo(
                getWallet(customer, PaymentCurrency.AFN).getReservedBalance()));

        assertEquals(0, new BigDecimal("10.00").compareTo(
                getWallet(customer, PaymentCurrency.USD).getReservedBalance()));

        User unchanged = userRepository.findById(customer.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("100.00").compareTo(unchanged.getCredit()));
        assertEquals(0, BigDecimal.ZERO.compareTo(unchanged.getReservedCredit()));
    }

    // 4. Insufficient wallet balance prevents order placement.
    @Test
    void customerShouldNotOrderWithInsufficientWalletBalance() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));
        fundWallet(customer, PaymentCurrency.AFN, new BigDecimal("10.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 2)))
                .andExpect(status().isConflict());

        assertEquals(0, BigDecimal.ZERO.compareTo(
                getWallet(customer, PaymentCurrency.AFN).getReservedBalance()));

        assertEquals(10, productRepository.findById(product.getId())
                .orElseThrow().getStock());

        assertTrue(orderRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).isEmpty());
    }

    // 5. Insufficient stock prevents order placement.
    @Test
    void customerShouldNotOrderMoreThanAvailableStock() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));
        fundWallet(customer, PaymentCurrency.AFN, new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 2, true);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 3)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OUT_OF_STOCK"));

        assertEquals(2, productRepository.findById(product.getId())
                .orElseThrow().getStock());

        assertTrue(orderRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).isEmpty());
    }

    // 6. Unavailable products cannot be ordered.
    @Test
    void customerShouldNotOrderUnavailableProduct() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));
        fundWallet(customer, PaymentCurrency.AFN, new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, false);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_UNAVAILABLE"));

        assertTrue(orderRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).isEmpty());
    }

    // 7. Pending customers cannot place orders.
    @Test
    void pendingCustomerShouldNotPlaceOrder() throws Exception {

        User customer = createUser(new BigDecimal("100.00"), UserStatus.PENDING);
        Product product = createProduct(new BigDecimal("10.00"), 10, true);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 1)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        assertEquals(10, productRepository.findById(product.getId())
                .orElseThrow().getStock());

        assertTrue(orderRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).isEmpty());
    }

    // 8. Unauthenticated users cannot place orders.
    @Test
    void orderCreationShouldRequireAuthentication() throws Exception {

        Product product = createProduct(new BigDecimal("10.00"), 10, true);

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 1)))
                .andExpect(status().isUnauthorized());
    }

    // 9. Customers can see only their own orders.
    @Test
    void customerShouldSeeOnlyOwnOrders() throws Exception {

        User firstCustomer = createUser(new BigDecimal("100.00"));
        User secondCustomer = createUser(new BigDecimal("100.00"));

        Product firstProduct = createProduct(new BigDecimal("10.00"), 10, true);
        Product secondProduct = createProduct(new BigDecimal("15.00"), 10, true);

        createOrderThroughApi(firstCustomer, firstProduct, 1);
        createOrderThroughApi(secondCustomer, secondProduct, 1);

        mockMvc.perform(get("/api/orders/mine")
                        .header("Authorization", "Bearer " + tokenFor(firstCustomer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId")
                        .value(String.valueOf(firstCustomer.getId())));
    }

    // 10. Customers cannot access another customer's order.
    @Test
    void customerShouldNotAccessAnotherCustomersOrder() throws Exception {

        User firstCustomer = createUser(new BigDecimal("100.00"));
        User secondCustomer = createUser(new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        Order order = createOrderThroughApi(firstCustomer, product, 1);

        mockMvc.perform(get("/api/orders/mine/" + order.getId())
                        .header("Authorization", "Bearer " + tokenFor(secondCustomer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    // 11. Customer order history requires authentication.
    @Test
    void customerOrderHistoryShouldRequireAuthentication() throws Exception {

        mockMvc.perform(get("/api/orders/mine"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/orders/mine/1"))
                .andExpect(status().isUnauthorized());
    }

    // 12. Admin can see all orders and individual order details.
    @Test
    void adminShouldSeeAllOrdersAndOrderDetails() throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        Order order = createOrderThroughApi(customer, product, 1);

        mockMvc.perform(get("/api/admin/orders")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + order.getId() + "')]").exists());

        mockMvc.perform(get("/api/admin/orders/" + order.getId())
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(String.valueOf(order.getId())))
                .andExpect(jsonPath("$.status").value("pending"));
    }

    // 13. Customers cannot access admin order endpoints.
    @Test
    void regularCustomerShouldNotAccessAdminOrderEndpoints() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));

        mockMvc.perform(get("/api/admin/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/orders/1")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/admin/orders/1/status")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "approved"}
                                """))
                .andExpect(status().isForbidden());
    }

    // 14. Admin approval consumes the wallet reservation.
    @Test
    void adminShouldApproveOrderAndConsumeReservedWalletFunds() throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        Order order = createOrderThroughApi(customer, product, 2);

        updateOrderStatus(admin, order.getId(), "approved");

        Wallet wallet = getWallet(customer, PaymentCurrency.AFN);
        assertEquals(0, new BigDecimal("80.00").compareTo(wallet.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getReservedBalance()));

        User unchanged = userRepository.findById(customer.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("100.00").compareTo(unchanged.getCredit()));
        assertEquals(0, BigDecimal.ZERO.compareTo(unchanged.getReservedCredit()));

        assertEquals(OrderStatus.APPROVED,
                orderRepository.findById(order.getId()).orElseThrow().getStatus());

        assertEquals(8, productRepository.findById(product.getId())
                .orElseThrow().getStock());

        var transactions = walletTransactionRepository
                .findByWalletIdOrderByCreatedAtDesc(wallet.getId());

        assertTrue(transactions.stream()
                .anyMatch(t -> t.getType() == WalletTransactionType.RESERVE));

        assertTrue(transactions.stream()
                .anyMatch(t -> t.getType() == WalletTransactionType.PURCHASE));
    }

    // 15. Admin rejection releases reservations and restores stock.
    @Test
    void adminShouldRejectOrderAndReleaseWalletReservations() throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        Order order = createOrderThroughApi(customer, product, 2);

        updateOrderStatus(admin, order.getId(), "rejected");

        Wallet wallet = getWallet(customer, PaymentCurrency.AFN);
        assertEquals(0, new BigDecimal("100.00").compareTo(wallet.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getReservedBalance()));

        assertEquals(10, productRepository.findById(product.getId())
                .orElseThrow().getStock());

        assertEquals(OrderStatus.REJECTED,
                orderRepository.findById(order.getId()).orElseThrow().getStatus());

        assertTrue(walletTransactionRepository
                .findByWalletIdOrderByCreatedAtDesc(wallet.getId())
                .stream()
                .anyMatch(t -> t.getType() == WalletTransactionType.RELEASE));
    }

    // 16. Cancelling a pending order releases wallet funds.
    @Test
    void adminShouldCancelPendingOrderAndReleaseWalletReservations() throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        Order order = createOrderThroughApi(customer, product, 2);

        updateOrderStatus(admin, order.getId(), "cancelled");

        Wallet wallet = getWallet(customer, PaymentCurrency.AFN);
        assertEquals(0, new BigDecimal("100.00").compareTo(wallet.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getReservedBalance()));

        assertEquals(10, productRepository.findById(product.getId())
                .orElseThrow().getStock());

        assertEquals(OrderStatus.CANCELLED,
                orderRepository.findById(order.getId()).orElseThrow().getStatus());
    }

    // 17. Cancelling an approved order refunds the wallet.
    @Test
    void adminShouldRefundWalletWhenCancellingApprovedOrder() throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        Order order = createOrderThroughApi(customer, product, 2);

        updateOrderStatus(admin, order.getId(), "approved");
        updateOrderStatus(admin, order.getId(), "cancelled");

        Wallet wallet = getWallet(customer, PaymentCurrency.AFN);
        assertEquals(0, new BigDecimal("100.00").compareTo(wallet.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(wallet.getReservedBalance()));

        User unchanged = userRepository.findById(customer.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("100.00").compareTo(unchanged.getCredit()));

        assertEquals(10, productRepository.findById(product.getId())
                .orElseThrow().getStock());

        var transactions = walletTransactionRepository
                .findByWalletIdOrderByCreatedAtDesc(wallet.getId());

        assertTrue(transactions.stream()
                .anyMatch(t -> t.getType() == WalletTransactionType.PURCHASE));

        assertTrue(transactions.stream()
                .anyMatch(t -> t.getType() == WalletTransactionType.REFUND));
    }

    // 18. Mixed-currency approval consumes each currency reservation.
    @Test
    void adminShouldApproveMixedCurrencyOrder() throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("100.00"));

        fundWallet(customer, PaymentCurrency.AFN, new BigDecimal("100.00"));
        fundWallet(customer, PaymentCurrency.USD, new BigDecimal("50.00"));

        Product afnProduct = createProduct(
                new BigDecimal("100.00"), 10, true, PaymentCurrency.AFN);

        Product usdProduct = createProduct(
                new BigDecimal("5.00"), 10, true, PaymentCurrency.USD);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {"productId": %d, "quantity": 1},
                                        {"productId": %d, "quantity": 2}
                                    ]
                                }
                                """.formatted(afnProduct.getId(), usdProduct.getId())))
                .andExpect(status().isCreated());

        Order order = orderRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId())
                .get(0);

        updateOrderStatus(admin, order.getId(), "approved");

        assertEquals(0, BigDecimal.ZERO.compareTo(
                getWallet(customer, PaymentCurrency.AFN).getReservedBalance()));

        assertEquals(0, BigDecimal.ZERO.compareTo(
                getWallet(customer, PaymentCurrency.USD).getReservedBalance()));

        assertEquals(0, BigDecimal.ZERO.compareTo(
                getWallet(customer, PaymentCurrency.AFN).getBalance()));

        assertEquals(0, new BigDecimal("40.00").compareTo(
                getWallet(customer, PaymentCurrency.USD).getBalance()));
    }

    // 19. An approved order can progress to processing and completed.
    @Test
    void adminShouldProgressOrderThroughValidStatuses() throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        Order order = createOrderThroughApi(customer, product, 1);

        updateOrderStatus(admin, order.getId(), "approved");
        updateOrderStatus(admin, order.getId(), "processing");
        updateOrderStatus(admin, order.getId(), "completed");

        Order updated = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(OrderStatus.COMPLETED, updated.getStatus());

        mockMvc.perform(get("/api/admin/orders/" + order.getId())
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.timeline.length()").value(4))
                .andExpect(jsonPath("$.timeline[0].status").value("pending"))
                .andExpect(jsonPath("$.timeline[1].status").value("approved"))
                .andExpect(jsonPath("$.timeline[2].status").value("processing"))
                .andExpect(jsonPath("$.timeline[3].status").value("completed"));
    }

    // 20. Invalid status transitions are rejected.
    @Test
    void adminShouldNotMakeInvalidOrderStatusTransition() throws Exception {

        User admin = createAdmin();
        User customer = createUser(new BigDecimal("100.00"));

        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        Order order = createOrderThroughApi(customer, product, 1);

        mockMvc.perform(patch("/api/admin/orders/" + order.getId() + "/status")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "processing"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_CHANGE"));

        assertEquals(OrderStatus.PENDING,
                orderRepository.findById(order.getId()).orElseThrow().getStatus());

        assertEquals(0, new BigDecimal("10.00").compareTo(
                getWallet(customer, PaymentCurrency.AFN).getReservedBalance()));
    }

    // 21. Order request validates required fields and quantities.
    @Test
    void orderRequestShouldValidateItemsAndQuantities() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));
        Product product = createProduct(new BigDecimal("10.00"), 10, true);
        String token = tokenFor(customer);

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": []}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(product.getId(), 0)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {"quantity": 1}
                                    ]
                                }
                                """))
                .andExpect(status().isBadRequest());

        assertTrue(orderRepository
                .findByUserIdOrderByCreatedAtDesc(customer.getId()).isEmpty());
    }

    // 22. Admin receives 404 for a nonexistent order.
    @Test
    void adminShouldReceiveNotFoundForMissingOrder() throws Exception {

        User admin = createAdmin();

        mockMvc.perform(get("/api/admin/orders/999999999")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));

        mockMvc.perform(patch("/api/admin/orders/999999999/status")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "approved"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }
    // 23. Admin cannot use customer-only order endpoints.
    @Test
    void adminShouldNotAccessCustomerOrderEndpoints() throws Exception {

        User admin = createAdmin();

        mockMvc.perform(get("/api/orders/mine")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/orders/mine/1")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/orders")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": []}
                                """))
                .andExpect(status().isForbidden());
    }

    // 24. Regular users cannot access admin order endpoints.
    @Test
    void userShouldNotAccessAdminOrderEndpoints() throws Exception {

        User customer = createUser(new BigDecimal("100.00"));

        mockMvc.perform(get("/api/admin/orders")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/orders/1")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }

    // 25. Protected order endpoints reject unauthenticated requests.
    @Test
    void protectedOrderEndpointsShouldRejectUnauthenticatedRequests()
            throws Exception {

        mockMvc.perform(get("/api/orders/mine"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/orders"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": []}
                                """))
                .andExpect(status().isUnauthorized());
    }
}
