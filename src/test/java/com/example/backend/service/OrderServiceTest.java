
package com.example.backend.service;

import com.example.backend.dto.OrderLineRequest;
import com.example.backend.dto.OrderRequest;
import com.example.backend.entity.*;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.OrderRepository;
import com.example.backend.repository.ProductRepository;
import com.example.backend.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private WalletService walletService;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private OrderService orderService;

    private User user;
    private Product product;

    @BeforeEach
    void setUp() {
        user = createUser(1L, UserStatus.APPROVED);
        product = createProduct(10L, "Test Product", "10.00", 10, PaymentCurrency.AFN);
    }

    // -------------------------------------------------
    // PLACE ORDER TESTS
    // -------------------------------------------------

    @Test
    void placeOrderCreatesPendingOrderAndReservesWalletFunds() {

        mockApprovedUser();
        mockProduct(product);

        when(orderRepository.save(any(Order.class)))
                .thenAnswer(invocation -> {
                    Order saved = invocation.getArgument(0);
                    setOrderId(saved, 100L);
                    return saved;
                });

        OrderRequest request = new OrderRequest(
                List.of(new OrderLineRequest(10L, 2)));

        var response = orderService.placeOrder("customer@test.com", request);

        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());

        Order savedOrder = captor.getValue();

        assertEquals(OrderStatus.PENDING, savedOrder.getStatus());
        assertEquals(new BigDecimal("20.00"), savedOrder.getTotal());
        assertEquals(Map.of("AFN", new BigDecimal("20.00")),
                savedOrder.getTotalsByCurrency());
        assertEquals(PaymentCurrency.AFN, savedOrder.getItems().get(0).getCurrency());
        assertEquals(2, savedOrder.getItems().get(0).getQuantity());
        assertEquals(8, product.getStock());

        verify(walletService).reserve(
                1L,
                PaymentCurrency.AFN,
                new BigDecimal("20.00"),
                "Wallet funds reserved for order #100",
                "ORDER",
                "100");

        verify(notificationService).notify(
                eq(user), eq("order"), eq("Order placed"), contains("100"));

        assertNotNull(response);
    }

    @Test
    void placeOrderMergesDuplicateProductLines() {

        mockApprovedUser();
        mockProduct(product);

        when(orderRepository.save(any(Order.class)))
                .thenAnswer(invocation -> {
                    Order saved = invocation.getArgument(0);
                    setOrderId(saved, 101L);
                    return saved;
                });

        OrderRequest request = new OrderRequest(List.of(
                new OrderLineRequest(10L, 2),
                new OrderLineRequest(10L, 3)));

        orderService.placeOrder("customer@test.com", request);

        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());

        Order savedOrder = captor.getValue();

        assertEquals(1, savedOrder.getItems().size());
        assertEquals(5, savedOrder.getItems().get(0).getQuantity());
        assertEquals(new BigDecimal("50.00"), savedOrder.getTotal());
        assertEquals(5, product.getStock());

        verify(walletService).reserve(
                eq(1L),
                eq(PaymentCurrency.AFN),
                eq(new BigDecimal("50.00")),
                anyString(),
                eq("ORDER"),
                eq("101"));
    }

    @Test
    void placeOrderSupportsMixedCurrenciesAndDoesNotCombineTotals() {

        Product usdProduct = createProduct(
                20L, "USD Product", "5.00", 10, PaymentCurrency.USD);

        mockApprovedUser();
        mockProduct(product);
        mockProduct(usdProduct);

        when(orderRepository.save(any(Order.class)))
                .thenAnswer(invocation -> {
                    Order saved = invocation.getArgument(0);
                    setOrderId(saved, 102L);
                    return saved;
                });

        OrderRequest request = new OrderRequest(List.of(
                new OrderLineRequest(20L, 2),
                new OrderLineRequest(10L, 1)));

        orderService.placeOrder("customer@test.com", request);

        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());

        Order savedOrder = captor.getValue();

        assertNull(savedOrder.getTotal());
        assertEquals(
                Map.of(
                        "AFN", new BigDecimal("10.00"),
                        "USD", new BigDecimal("10.00")),
                savedOrder.getTotalsByCurrency());

        assertEquals(2, savedOrder.getItems().size());

        verify(walletService).reserve(
                1L, PaymentCurrency.AFN, new BigDecimal("10.00"),
                "Wallet funds reserved for order #102", "ORDER", "102");

        verify(walletService).reserve(
                1L, PaymentCurrency.USD, new BigDecimal("10.00"),
                "Wallet funds reserved for order #102", "ORDER", "102");
    }

    @Test
    void placeOrderLocksProductsInAscendingIdOrder() {

        Product secondProduct = createProduct(
                20L, "Second Product", "5.00", 10, PaymentCurrency.AFN);

        mockApprovedUser();
        mockProduct(product);
        mockProduct(secondProduct);

        when(orderRepository.save(any(Order.class)))
                .thenAnswer(invocation -> {
                    Order saved = invocation.getArgument(0);
                    setOrderId(saved, 103L);
                    return saved;
                });

        OrderRequest request = new OrderRequest(List.of(
                new OrderLineRequest(20L, 1),
                new OrderLineRequest(10L, 1)));

        orderService.placeOrder("customer@test.com", request);

        InOrder inOrder = inOrder(productRepository);
        inOrder.verify(productRepository).findByIdForUpdate(10L);
        inOrder.verify(productRepository).findByIdForUpdate(20L);
    }

    @Test
    void placeOrderFailsWhenUserDoesNotExist() {

        when(userRepository.findByEmail("missing@test.com"))
                .thenReturn(Optional.empty());

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "missing@test.com",
                        new OrderRequest(List.of(new OrderLineRequest(10L, 1)))));

        verifyNoInteractions(walletService);
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrderFailsWhenUserIsNotApproved() {

        user.setStatus(UserStatus.PENDING);

        when(userRepository.findByEmail("customer@test.com"))
                .thenReturn(Optional.of(user));
        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(user));

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(List.of(new OrderLineRequest(10L, 1)))));

        verify(orderRepository, never()).save(any());
        verifyNoInteractions(walletService);
    }
    @Test
    void placeOrderFailsWhenUserIsNotCustomer() {

        user.setRole(Role.ADMIN);
        mockApprovedUser();

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(List.of(
                                new OrderLineRequest(10L, 1)))));

        verify(orderRepository, never()).save(any());
        verifyNoInteractions(walletService);
    }
    @Test
    void placeOrderRejectsNullRequest() {
        mockApprovedUser();

        assertThrows(ApiException.class,
                () -> orderService.placeOrder("customer@test.com", null));
    }

    @Test
    void placeOrderRejectsEmptyItems() {
        mockApprovedUser();

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(Collections.emptyList())));
    }

    @Test
    void placeOrderRejectsNullQuantityWithoutThrowingNullPointerException() {
        mockApprovedUser();

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(List.of(
                                new OrderLineRequest(10L, null)))));

        verify(orderRepository, never()).save(any());
        verifyNoInteractions(walletService);
    }

    @Test
    void placeOrderRejectsMissingProduct() {

        mockApprovedUser();
        when(productRepository.findByIdForUpdate(99L))
                .thenReturn(Optional.empty());

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(List.of(new OrderLineRequest(99L, 1)))));
    }

    @Test
    void placeOrderRejectsUnavailableProduct() {

        product.setAvailable(false);
        mockApprovedUser();
        mockProduct(product);

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(List.of(new OrderLineRequest(10L, 1)))));

        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrderRejectsInsufficientStock() {

        product.setStock(1);
        mockApprovedUser();
        mockProduct(product);

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(List.of(new OrderLineRequest(10L, 2)))));

        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrderRejectsInvalidProductPrice() {

        product.setPrice(BigDecimal.ZERO);
        mockApprovedUser();
        mockProduct(product);

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(List.of(new OrderLineRequest(10L, 1)))));

        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrderRejectsProductWithoutCurrency() {

        product.setCurrency(null);
        mockApprovedUser();
        mockProduct(product);

        assertThrows(ApiException.class,
                () -> orderService.placeOrder(
                        "customer@test.com",
                        new OrderRequest(List.of(new OrderLineRequest(10L, 1)))));

        verify(orderRepository, never()).save(any());
        verifyNoInteractions(walletService);
    }

    @Test
    void placeOrderRejectsDuplicateQuantityOverflow() {

        mockApprovedUser();

        OrderRequest request = new OrderRequest(List.of(
                new OrderLineRequest(10L, Integer.MAX_VALUE),
                new OrderLineRequest(10L, 1)));

        assertThrows(ApiException.class,
                () -> orderService.placeOrder("customer@test.com", request));

        verify(productRepository, never()).findByIdForUpdate(anyLong());
        verify(orderRepository, never()).save(any());
    }

    // -------------------------------------------------
    // CUSTOMER ORDER QUERY TESTS
    // -------------------------------------------------

    @Test
    void listMineReturnsCustomerOrders() {

        when(userRepository.findByEmail("customer@test.com"))
                .thenReturn(Optional.of(user));
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(createOrder(100L, user, product)));

        assertEquals(1, orderService.listMine("customer@test.com").size());
    }

    @Test
    void listMineReturnsEmptyListWhenNoOrdersExist() {

        when(userRepository.findByEmail("customer@test.com"))
                .thenReturn(Optional.of(user));
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(1L))
                .thenReturn(Collections.emptyList());

        assertTrue(orderService.listMine("customer@test.com").isEmpty());
    }

    @Test
    void getMineReturnsCustomerOrder() {

        when(userRepository.findByEmail("customer@test.com"))
                .thenReturn(Optional.of(user));
        when(orderRepository.findByIdAndUserId(100L, 1L))
                .thenReturn(Optional.of(createOrder(100L, user, product)));

        assertNotNull(orderService.getMine("customer@test.com", 100L));
    }

    @Test
    void getMineDoesNotReturnAnotherCustomersOrder() {

        when(userRepository.findByEmail("customer@test.com"))
                .thenReturn(Optional.of(user));
        when(orderRepository.findByIdAndUserId(100L, 1L))
                .thenReturn(Optional.empty());

        assertThrows(ApiException.class,
                () -> orderService.getMine("customer@test.com", 100L));
    }

    @Test
    void listAllReturnsAllOrders() {

        when(orderRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of(createOrder(100L, user, product)));

        assertEquals(1, orderService.listAll().size());
    }

    @Test
    void getAnyReturnsExistingOrder() {

        when(orderRepository.findById(100L))
                .thenReturn(Optional.of(createOrder(100L, user, product)));

        assertNotNull(orderService.getAny(100L));
    }

    // -------------------------------------------------
    // ADMIN STATUS UPDATE TESTS
    // -------------------------------------------------

    @Test
    void approveOrderConsumesReservedWalletFunds() {

        Order order = createOrder(100L, user, product);
        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(order));

        orderService.updateStatus(100L, "APPROVED", "Approved");

        assertEquals(OrderStatus.APPROVED, order.getStatus());

        verify(walletService).consumeReserved(
                1L,
                PaymentCurrency.AFN,
                new BigDecimal("20.00"),
                "Payment for approved order #100",
                "ORDER",
                "100");

        verify(walletService, never()).releaseReserved(
                anyLong(), any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void rejectOrderReleasesWalletFundsAndRestoresStock() {

        Order order = createOrder(100L, user, product);
        product.setStock(8);

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(order));
        when(productRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(product));

        orderService.updateStatus(100L, "REJECTED", "Not available");

        assertEquals(OrderStatus.REJECTED, order.getStatus());
        assertEquals(10, product.getStock());
        assertEquals("Not available", order.getAdminNote());

        verify(walletService).releaseReserved(
                1L,
                PaymentCurrency.AFN,
                new BigDecimal("20.00"),
                "Wallet reservation released for order #100",
                "ORDER",
                "100");
    }

    @Test
    void cancelPendingOrderReleasesWalletFundsAndRestoresStock() {

        Order order = createOrder(100L, user, product);
        product.setStock(8);

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(order));
        when(productRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(product));

        orderService.updateStatus(100L, "CANCELLED", null);

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals(10, product.getStock());

        verify(walletService).releaseReserved(
                1L,
                PaymentCurrency.AFN,
                new BigDecimal("20.00"),
                "Wallet reservation released for order #100",
                "ORDER",
                "100");

        verify(walletService, never()).refund(
                anyLong(), any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void cancelApprovedOrderRefundsWalletAndRestoresStock() {

        Order order = createOrder(100L, user, product);
        order.setStatus(OrderStatus.APPROVED);
        product.setStock(8);

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(order));
        when(productRepository.findByIdForUpdate(10L))
                .thenReturn(Optional.of(product));

        orderService.updateStatus(100L, "CANCELLED", null);

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals(10, product.getStock());

        verify(walletService).refund(
                1L,
                PaymentCurrency.AFN,
                new BigDecimal("20.00"),
                "Refund for cancelled order #100",
                "ORDER",
                "100");

        verifyNoInteractions(userRepository);
    }

    @Test
    void approvedOrderCanMoveToProcessing() {

        Order order = createOrder(100L, user, product);
        order.setStatus(OrderStatus.APPROVED);

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(order));

        orderService.updateStatus(100L, "PROCESSING", null);

        assertEquals(OrderStatus.PROCESSING, order.getStatus());
        verifyNoInteractions(walletService);
        verifyNoInteractions(productRepository);
    }

    @Test
    void processingOrderCanMoveToCompleted() {

        Order order = createOrder(100L, user, product);
        order.setStatus(OrderStatus.PROCESSING);

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(order));

        orderService.updateStatus(100L, "COMPLETED", null);

        assertEquals(OrderStatus.COMPLETED, order.getStatus());
        verifyNoInteractions(walletService);
        verifyNoInteractions(productRepository);
    }

    @Test
    void updateStatusRejectsInvalidStatusText() {

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(createOrder(100L, user, product)));

        assertThrows(ApiException.class,
                () -> orderService.updateStatus(100L, "UNKNOWN_STATUS", null));
    }

    @Test
    void updateStatusRejectsInvalidTransition() {

        Order order = createOrder(100L, user, product);
        order.setStatus(OrderStatus.COMPLETED);

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(order));

        assertThrows(ApiException.class,
                () -> orderService.updateStatus(100L, "APPROVED", null));

        verifyNoInteractions(walletService);
        verifyNoInteractions(productRepository);
    }

    @Test
    void updateStatusRejectsMissingOrder() {

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.empty());

        assertThrows(ApiException.class,
                () -> orderService.updateStatus(100L, "APPROVED", null));
    }

    @Test
    void updateStatusRejectsHistoricalOrderWithoutCurrencyTotals() {

        Order order = createOrder(100L, user, product);
        order.setTotalsByCurrency(Collections.emptyMap());

        when(orderRepository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(order));

        assertThrows(ApiException.class,
                () -> orderService.updateStatus(100L, "APPROVED", null));

        verifyNoInteractions(walletService);
    }

    // -------------------------------------------------
    // HELPERS
    // -------------------------------------------------

    private void mockApprovedUser() {
        when(userRepository.findByEmail("customer@test.com"))
                .thenReturn(Optional.of(user));
        when(userRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(user));
    }

    private void mockProduct(Product value) {
        when(productRepository.findByIdForUpdate(value.getId()))
                .thenReturn(Optional.of(value));
    }

    private User createUser(Long id, UserStatus status) {
        User result = new User();
        result.setId(id);
        result.setFullName("Test Customer");
        result.setEmail("customer@test.com");
        result.setPhone("0700000000");
        result.setStatus(status);
        result.setCredit(new BigDecimal("100.00"));
        result.setReservedCredit(BigDecimal.ZERO);
        result.setRole(Role.USER);
        return result;
    }

    private Product createProduct(
            Long id,
            String name,
            String price,
            int stock,
            PaymentCurrency currency) {

        Product result = new Product();
        result.setId(id);
        result.setName(Map.of("en", name));
        result.setPrice(new BigDecimal(price));
        result.setStock(stock);
        result.setAvailable(true);
        result.setCurrency(currency);
        return result;
    }

    private Order createOrder(Long id, User buyer, Product orderedProduct) {

        Order order = new Order();
        setOrderId(order, id);

        order.setUser(buyer);
        order.setTotal(new BigDecimal("20.00"));
        order.setTotalsByCurrency(
                Map.of("AFN", new BigDecimal("20.00")));
        order.setStatus(OrderStatus.PENDING);

        OrderItem item = new OrderItem();
        item.setProduct(orderedProduct);
        item.setProductName(orderedProduct.getName());
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("10.00"));
        item.setCurrency(PaymentCurrency.AFN);

        order.addItem(item);
        order.addEvent(new OrderEvent(OrderStatus.PENDING));

        return order;
    }

    private void setOrderId(Order order, Long id) {
        try {
            Field field = Order.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(order, id);
        } catch (ReflectiveOperationException exception) {
            throw new RuntimeException(exception);
        }
    }
}
