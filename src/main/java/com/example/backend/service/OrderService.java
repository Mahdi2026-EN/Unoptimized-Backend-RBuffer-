
package com.example.backend.service;

import com.example.backend.dto.OrderLineRequest;
import com.example.backend.dto.OrderRequest;
import com.example.backend.dto.OrderResponse;
import com.example.backend.entity.*;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.OrderRepository;
import com.example.backend.repository.ProductRepository;
import com.example.backend.repository.UserRepository;
import com.example.backend.util.EnumParser;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
public class OrderService {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.of(
            OrderStatus.PENDING,
            EnumSet.of(
                    OrderStatus.APPROVED,
                    OrderStatus.REJECTED,
                    OrderStatus.CANCELLED),

            OrderStatus.APPROVED,
            EnumSet.of(
                    OrderStatus.PROCESSING,
                    OrderStatus.CANCELLED),

            OrderStatus.PROCESSING,
            EnumSet.of(OrderStatus.COMPLETED)
    );

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final WalletService walletService;
    private final NotificationService notificationService;

    public OrderService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            WalletService walletService,
            NotificationService notificationService) {

        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.walletService = walletService;
        this.notificationService = notificationService;
    }

    // -------------------------------------------------
    // CUSTOMER PLACES AN ORDER
    // -------------------------------------------------

    @Transactional
    public OrderResponse placeOrder(
            String email,
            OrderRequest request) {

        User buyer = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"));

        User user = userRepository.findByIdForUpdate(buyer.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"));

        if (user.getRole() != Role.USER
                || user.getStatus() != UserStatus.APPROVED) {

            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_NOT_APPROVED",
                    "Only approved customer accounts can place orders");
        }

        if (request == null
                || request.items() == null
                || request.items().isEmpty()) {

            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_ORDER",
                    "An order must contain at least one product");
        }

        // Merge duplicate product lines and lock products in ID order.
        Map<Long, Integer> quantities = new TreeMap<>();

        for (OrderLineRequest line : request.items()) {

            if (line == null
                    || line.productId() == null
                    || line.quantity() == null
                    || line.quantity() <= 0) {

                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_ORDER_ITEM",
                        "Product and quantity must be valid");
            }

            try {
                quantities.merge(
                        line.productId(),
                        line.quantity(),
                        Math::addExact);

            } catch (ArithmeticException exception) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_ORDER_QUANTITY",
                        "The requested quantity is too large");
            }
        }

        Order order = new Order();
        order.setUser(user);

        // Currency enum ordering provides deterministic wallet lock order.
        Map<PaymentCurrency, BigDecimal> totals = new TreeMap<>();

        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {

            Product product = productRepository
                    .findByIdForUpdate(entry.getKey())
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "PRODUCT_NOT_FOUND",
                            "Product not found"));

            int quantity = entry.getValue();

            if (!Boolean.TRUE.equals(product.getAvailable())) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "PRODUCT_UNAVAILABLE",
                        "This product is not available");
            }

            if (product.getStock() == null
                    || product.getStock() < quantity) {

                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "OUT_OF_STOCK",
                        "Not enough stock for this product");
            }

            if (product.getPrice() == null
                    || product.getPrice().compareTo(BigDecimal.ZERO) <= 0) {

                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "INVALID_PRODUCT_PRICE",
                        "The product has an invalid price");
            }

            PaymentCurrency currency = product.getCurrency();

            if (currency == null) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "PRODUCT_CURRENCY_REQUIRED",
                        "The product currency must be assigned before it can be purchased");
            }

            BigDecimal lineTotal = product.getPrice()
                    .multiply(BigDecimal.valueOf(quantity));

            OrderItem item = new OrderItem();
            item.setProduct(product);
            item.setProductName(product.getName());
            item.setQuantity(quantity);

            // Save price and currency snapshots.
            item.setUnitPrice(product.getPrice());
            item.setCurrency(currency);

            order.addItem(item);

            totals.merge(currency, lineTotal, BigDecimal::add);

            // Reserve stock immediately.
            product.setStock(product.getStock() - quantity);
        }

        // Store separate totals. Never add different currencies together.
        Map<String, BigDecimal> totalsByCurrency = new LinkedHashMap<>();

        for (Map.Entry<PaymentCurrency, BigDecimal> entry : totals.entrySet()) {
            totalsByCurrency.put(
                    entry.getKey().name(),
                    entry.getValue());
        }

        order.setTotalsByCurrency(totalsByCurrency);

        // Keep the old total only when the order has one currency.
        // Mixed-currency orders have no combined total.
        order.setTotal(
                totals.size() == 1
                        ? totals.values().iterator().next()
                        : null);

        order.setStatus(OrderStatus.PENDING);
        order.addEvent(new OrderEvent(OrderStatus.PENDING));

        Order saved = orderRepository.save(order);

        // Reserve each currency independently.
        for (Map.Entry<PaymentCurrency, BigDecimal> entry : totals.entrySet()) {

            PaymentCurrency currency = entry.getKey();
            BigDecimal amount = entry.getValue();

            walletService.reserve(
                    user.getId(),
                    currency,
                    amount,
                    "Wallet funds reserved for order #" + saved.getId(),
                    "ORDER",
                    String.valueOf(saved.getId()));
        }

        notificationService.notify(
                user,
                "order",
                "Order placed",
                "Your order #" + saved.getId()
                        + " was placed and is waiting for review.");

        return OrderResponse.from(saved);
    }

    // -------------------------------------------------
    // CUSTOMER ORDER RETRIEVAL
    // -------------------------------------------------

    @Transactional(readOnly = true)
    public List<OrderResponse> listMine(String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"));

        return orderRepository
                .findByUserIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(OrderResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse getMine(String email, Long id) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"));

        return orderRepository.findByIdAndUserId(id, user.getId())
                .map(OrderResponse::from)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "ORDER_NOT_FOUND",
                        "Order not found"));
    }

    // -------------------------------------------------
    // ADMIN ORDER RETRIEVAL
    // -------------------------------------------------

    @Transactional(readOnly = true)
    public List<OrderResponse> listAll() {

        return orderRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(OrderResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderResponse getAny(Long id) {

        return orderRepository.findById(id)
                .map(OrderResponse::from)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "ORDER_NOT_FOUND",
                        "Order not found"));
    }

    // -------------------------------------------------
    // ADMIN CHANGES ORDER STATUS
    // -------------------------------------------------

    @Transactional
    public OrderResponse updateStatus(
            Long id,
            String statusText,
            String note) {

        Order order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "ORDER_NOT_FOUND",
                        "Order not found"));

        OrderStatus current = order.getStatus();

        OrderStatus target = EnumParser.parse(
                OrderStatus.class,
                statusText,
                "INVALID_STATUS");

        Set<OrderStatus> next = ALLOWED.getOrDefault(
                current,
                Set.of());

        if (!next.contains(target)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATUS_CHANGE",
                    "The order cannot change from "
                            + current.name().toLowerCase()
                            + " to "
                            + target.name().toLowerCase());
        }

        Map<PaymentCurrency, BigDecimal> totals =
                getOrderTotals(order);

        Long userId = order.getUser().getId();
        String orderReference = String.valueOf(order.getId());

        if (target == OrderStatus.APPROVED) {

            // Permanently consume each currency reservation.
            for (Map.Entry<PaymentCurrency, BigDecimal> entry
                    : totals.entrySet()) {

                walletService.consumeReserved(
                        userId,
                        entry.getKey(),
                        entry.getValue(),
                        "Payment for approved order #" + order.getId(),
                        "ORDER",
                        orderReference);
            }

        } else if (target == OrderStatus.REJECTED) {

            // Release every currency reservation.
            releaseOrderReservations(order, totals);

            restoreStock(order);

        } else if (target == OrderStatus.CANCELLED) {

            if (current == OrderStatus.PENDING) {

                // Pending order: release reserved wallet funds.
                releaseOrderReservations(order, totals);

            } else if (current == OrderStatus.APPROVED) {

                // Approved order: refund each currency independently.
                refundApprovedOrder(order, totals);
            }

            restoreStock(order);
        }

        order.setStatus(target);

        if (note != null && !note.isBlank()) {
            order.setAdminNote(note.trim());
        }

        order.addEvent(new OrderEvent(target));

        notificationService.notify(
                order.getUser(),
                "order",
                "Order " + target.name().toLowerCase(),
                "Your order #" + order.getId()
                        + " is now " + target.name().toLowerCase() + ".");

        return OrderResponse.from(order);
    }

    // -------------------------------------------------
    // WALLET RESERVATION HELPERS
    // -------------------------------------------------

    private void releaseOrderReservations(
            Order order,
            Map<PaymentCurrency, BigDecimal> totals) {

        Long userId = order.getUser().getId();
        String orderReference = String.valueOf(order.getId());

        for (Map.Entry<PaymentCurrency, BigDecimal> entry
                : totals.entrySet()) {

            walletService.releaseReserved(
                    userId,
                    entry.getKey(),
                    entry.getValue(),
                    "Wallet reservation released for order #"
                            + order.getId(),
                    "ORDER",
                    orderReference);
        }
    }

    private void refundApprovedOrder(
            Order order,
            Map<PaymentCurrency, BigDecimal> totals) {

        Long userId = order.getUser().getId();
        String orderReference = String.valueOf(order.getId());

        for (Map.Entry<PaymentCurrency, BigDecimal> entry
                : totals.entrySet()) {

            walletService.refund(
                    userId,
                    entry.getKey(),
                    entry.getValue(),
                    "Refund for cancelled order #" + order.getId(),
                    "ORDER",
                    orderReference);
        }
    }

    // Read and validate the currency totals saved with the order.
    private Map<PaymentCurrency, BigDecimal> getOrderTotals(Order order) {

        Map<String, BigDecimal> storedTotals = order.getTotalsByCurrency();

        if (storedTotals == null || storedTotals.isEmpty()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ORDER_CURRENCY_DATA_MISSING",
                    "This order does not contain currency totals and cannot be processed by the wallet system");
        }

        Map<PaymentCurrency, BigDecimal> totals = new TreeMap<>();

        for (Map.Entry<String, BigDecimal> entry : storedTotals.entrySet()) {

            PaymentCurrency currency;

            try {
                currency = PaymentCurrency.valueOf(entry.getKey());

            } catch (IllegalArgumentException | NullPointerException exception) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "INVALID_ORDER_CURRENCY",
                        "The order contains an unsupported currency");
            }

            BigDecimal amount = entry.getValue();

            if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "INVALID_ORDER_TOTAL",
                        "The order contains an invalid currency total");
            }

            totals.put(currency, amount);
        }

        return totals;
    }

    // -------------------------------------------------
    // STOCK RESTORATION
    // -------------------------------------------------

    private void restoreStock(Order order) {

        Map<Long, Integer> quantities = new TreeMap<>();

        for (OrderItem item : order.getItems()) {

            if (item.getProduct() != null) {

                Long productId = item.getProduct().getId();

                try {
                    quantities.merge(
                            productId,
                            item.getQuantity(),
                            Math::addExact);

                } catch (ArithmeticException exception) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "INVALID_ORDER_QUANTITY",
                            "Unable to restore the order quantity");
                }
            }
        }

        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {

            Product product = productRepository
                    .findByIdForUpdate(entry.getKey())
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.CONFLICT,
                            "PRODUCT_NOT_FOUND",
                            "A product belonging to this order no longer exists"));

            try {
                product.setStock(
                        Math.addExact(
                                product.getStock(),
                                entry.getValue()));

            } catch (ArithmeticException exception) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "STOCK_OVERFLOW",
                        "Unable to restore product stock");
            }
        }
    }
}
