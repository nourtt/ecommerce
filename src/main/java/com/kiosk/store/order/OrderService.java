package com.kiosk.store.order;

import com.kiosk.store.account.UserRepository;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.config.StoreProperties;
import com.kiosk.store.payment.PaymentGateway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@Service
public class OrderService {
    private static final String NUMBER_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private final OrderRepository orders;
    private final ProductRepository products;
    private final UserRepository users;
    private final Pricing pricing;
    private final StoreProperties store;
    private final PaymentGateway gateway; // null when card payment is not configured
    private final SecureRandom random = new SecureRandom();

    public OrderService(OrderRepository orders, ProductRepository products, UserRepository users,
                        Pricing pricing, StoreProperties store, ObjectProvider<PaymentGateway> gateway) {
        this.orders = orders;
        this.products = products;
        this.users = users;
        this.pricing = pricing;
        this.store = store;
        this.gateway = gateway.getIfAvailable();
    }

    public List<PaymentMethod> paymentMethods() {
        return gateway == null
                ? List.of(PaymentMethod.CASH_ON_DELIVERY)
                : List.of(PaymentMethod.CARD, PaymentMethod.CASH_ON_DELIVERY);
    }

    /**
     * Reserves stock, records the order and takes payment. Any failure rolls all of it back.
     *
     * <p>The order row is written before the charge so that a repeated checkout token hits the unique
     * key, and stops, before any money moves.
     */
    @Transactional
    public Order place(Long userId, Map<Long, Integer> cart, CheckoutForm form) {
        if (cart.isEmpty()) {
            throw new OrderException("Your cart is empty.");
        }
        if (!paymentMethods().contains(form.paymentMethod())) {
            throw new OrderException("That payment method is not available.");
        }

        // Always lock products in id order, so two overlapping checkouts cannot deadlock.
        Map<Long, Integer> quantities = new TreeMap<>(cart);
        quantities.forEach((productId, quantity) -> {
            if (products.reserve(productId, quantity) == 0) {
                throw new OrderException("Something in your cart just sold out. Check your cart and try again.");
            }
        });

        // Read prices after reserving: the rows are locked now, so they cannot change under us.
        List<Product> lines = new ArrayList<>(products.findByIdIn(quantities.keySet()));
        lines.sort(Comparator.comparing(Product::getId));
        Totals totals = pricing.totals(lines.stream()
                .map(p -> p.getPrice().multiply(BigDecimal.valueOf(quantities.get(p.getId()))))
                .toList());
        if (totals.total().compareTo(form.expectedTotal()) != 0) {
            throw new OrderException("Prices changed while you were checking out. Review the new total and place the order again.");
        }

        Order order = new Order(newNumber(), form.checkoutToken(), users.getReferenceById(userId),
                form.paymentMethod(), form.toAddress(), totals);
        lines.forEach(product -> order.addItem(product, quantities.get(product.getId())));
        orders.saveAndFlush(order);

        if (form.paymentMethod() == PaymentMethod.CARD) {
            PaymentGateway.Result result = gateway.charge(form.checkoutToken(), totals.total(), store.currency());
            if (!result.approved()) {
                throw new OrderException("Your card was declined. Try again or choose another way to pay.");
            }
            order.markPaid(result.reference());
        }
        return order;
    }

    public Optional<Order> findByCheckoutToken(String token, Long userId) {
        return orders.findByCheckoutTokenAndUserId(token, userId);
    }

    @Transactional
    public void cancelOwn(String number, Long userId) {
        Order order = lock(number);
        if (!order.getUser().getId().equals(userId)) {
            throw new OrderNotFoundException();
        }
        moveTo(order, OrderStatus.CANCELLED);
    }

    @Transactional
    public void changeStatus(String number, OrderStatus next) {
        moveTo(lock(number), next);
    }

    private Order lock(String number) {
        return orders.lockByNumber(number).orElseThrow(OrderNotFoundException::new);
    }

    private void moveTo(Order order, OrderStatus next) {
        if (!order.getStatus().canMoveTo(next)) {
            throw new OrderException("This order is already " + order.getStatus().getLabel().toLowerCase()
                    + ", so it can't be marked " + next.getLabel().toLowerCase() + ".");
        }
        order.setStatus(next);
        if (next == OrderStatus.DELIVERED && order.getPaymentMethod() == PaymentMethod.CASH_ON_DELIVERY) {
            order.setPaymentStatus(PaymentStatus.PAID);
        }
        if (next == OrderStatus.CANCELLED) {
            order.getItems().stream()
                    .sorted(Comparator.comparing(item -> item.getProduct().getId()))
                    .forEach(item -> products.restock(item.getProduct().getId(), item.getQuantity()));
            refundIfPaid(order);
        }
    }

    private void refundIfPaid(Order order) {
        if (order.getPaymentStatus() != PaymentStatus.PAID) {
            order.setPaymentStatus(PaymentStatus.VOID);
            return;
        }
        if (gateway == null) {
            throw new OrderException("This order was paid by card, but no payment provider is configured to refund it.");
        }
        gateway.refund(order.getPaymentRef(), order.getTotal(), store.currency());
        order.setPaymentStatus(PaymentStatus.REFUNDED);
    }

    private String newNumber() {
        StringBuilder number = new StringBuilder("K-");
        for (int i = 0; i < 10; i++) {
            number.append(NUMBER_ALPHABET.charAt(random.nextInt(NUMBER_ALPHABET.length())));
        }
        return number.toString();
    }
}
