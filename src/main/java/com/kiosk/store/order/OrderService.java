package com.kiosk.store.order;

import com.kiosk.store.account.UserRepository;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.config.StoreProperties;
import com.kiosk.store.payment.PaymentGateway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {
    private static final String NUMBER_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private final OrderRepository orders;
    private final PaymentShareRepository shares;
    private final ProductRepository products;
    private final UserRepository users;
    private final Pricing pricing;
    private final StoreProperties store;
    private final PaymentGateway gateway; // null when card payment is not configured
    private final ApplicationEventPublisher events;
    private final SecureRandom random = new SecureRandom();

    public OrderService(OrderRepository orders, PaymentShareRepository shares, ProductRepository products,
                        UserRepository users, Pricing pricing, StoreProperties store,
                        ObjectProvider<PaymentGateway> gateway, ApplicationEventPublisher events) {
        this.orders = orders;
        this.shares = shares;
        this.products = products;
        this.users = users;
        this.pricing = pricing;
        this.store = store;
        this.gateway = gateway.getIfAvailable();
        this.events = events;
    }

    public List<PaymentMethod> paymentMethods() {
        return gateway == null
                ? List.of(PaymentMethod.CASH_ON_DELIVERY)
                : List.of(PaymentMethod.CARD, PaymentMethod.CASH_ON_DELIVERY);
    }

    /** Shared carts can also be split. That needs a card, because cash can't be collected up front. */
    public List<PaymentMethod> sharedPaymentMethods() {
        return gateway == null
                ? List.of(PaymentMethod.CASH_ON_DELIVERY)
                : List.of(PaymentMethod.SPLIT_CARD, PaymentMethod.CARD, PaymentMethod.CASH_ON_DELIVERY);
    }

    /** Orders one person's cart. */
    @Transactional
    public Order place(Long userId, Map<Long, Integer> cart, CheckoutForm form) {
        List<OrderLine> lines = cart.entrySet().stream()
                .map(entry -> new OrderLine(userId, entry.getKey(), entry.getValue())).toList();
        return place(userId, lines, null, paymentMethods(), form);
    }

    /**
     * Orders a shared cart. With split payment the order only reserves the stock and waits; it is placed
     * when the last person pays, or cancelled at the deadline.
     */
    @Transactional
    public Order placeShared(Long organizerId, Long sharedCartId, List<OrderLine> lines, CheckoutForm form) {
        Order order = place(organizerId, lines, sharedCartId, sharedPaymentMethods(), form);
        announce(order);
        return order;
    }

    /**
     * Reserves stock, records the order and takes payment. Any failure rolls all of it back.
     *
     * <p>The order row is written before the charge so that a repeated checkout token hits the unique
     * key, and stops, before any money moves.
     */
    private Order place(Long userId, List<OrderLine> lines, Long sharedCartId, List<PaymentMethod> allowed,
                        CheckoutForm form) {
        if (lines.isEmpty()) {
            throw new OrderException("Your cart is empty.");
        }
        if (!allowed.contains(form.paymentMethod())) {
            throw new OrderException("That payment method is not available.");
        }

        // Always lock products in id order, so two overlapping checkouts cannot deadlock.
        Map<Long, Integer> quantities = new TreeMap<>();
        lines.forEach(line -> quantities.merge(line.productId(), line.quantity(), Integer::sum));
        quantities.forEach((productId, quantity) -> {
            if (products.reserve(productId, quantity) == 0) {
                throw new OrderException("Something in your cart just sold out. Check your cart and try again.");
            }
        });

        // Read prices after reserving: the rows are locked now, so they cannot change under us.
        Map<Long, Product> byId = products.findByIdIn(quantities.keySet()).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, BigDecimal> itemTotals = new TreeMap<>(); // by buyer
        for (OrderLine line : lines) {
            BigDecimal price = byId.get(line.productId()).getPrice();
            itemTotals.merge(line.buyerId(), price.multiply(BigDecimal.valueOf(line.quantity())), BigDecimal::add);
        }
        Totals totals = pricing.totals(itemTotals.values());
        if (totals.total().compareTo(form.expectedTotal()) != 0) {
            throw new OrderException("The total changed while you were checking out. Review it and place the order again.");
        }

        Order order = new Order(newNumber(), form.checkoutToken(), users.getReferenceById(userId),
                form.paymentMethod(), form.toAddress(), totals, sharedCartId);
        lines.forEach(line -> order.addItem(users.getReferenceById(line.buyerId()), byId.get(line.productId()),
                line.quantity()));
        if (form.paymentMethod() == PaymentMethod.SPLIT_CARD) {
            order.awaitPaymentUntil(Instant.now().plus(store.splitPaymentWindow()));
        }
        orders.saveAndFlush(order);

        if (form.paymentMethod() == PaymentMethod.SPLIT_CARD) {
            pricing.split(itemTotals, totals.shippingFee()).forEach((buyerId, amount) ->
                    shares.save(new PaymentShare(order, users.getReferenceById(buyerId), amount)));
        } else if (form.paymentMethod() == PaymentMethod.CARD) {
            PaymentGateway.Result result = gateway.charge(form.checkoutToken(), totals.total(), store.currency());
            if (!result.approved()) {
                throw new OrderException("Your card was declined. Try again or choose another way to pay.");
            }
            order.markPaid(result.reference());
        }
        return order;
    }

    /**
     * Pays one part of a split order; the payer may be someone else. The last payment places the order.
     * Locking the order makes payments, cancellation and expiry take turns, so a part is never charged
     * twice or after the order was cancelled.
     *
     * @return false if the card was declined
     */
    @Transactional
    public boolean payShare(Long sharedCartId, Long shareId, Long payerId) {
        Order order = lock(shares.findOrderNumber(shareId, sharedCartId).orElseThrow(OrderNotFoundException::new));
        List<PaymentShare> all = shares.findByOrderIdOrderById(order.getId());
        PaymentShare share = all.stream().filter(s -> s.getId().equals(shareId)).findFirst()
                .orElseThrow(OrderNotFoundException::new);
        if (share.isPaid()) {
            return true; // a double click, or someone else was faster
        }
        if (order.getStatus() != OrderStatus.AWAITING_PAYMENT || order.isPastPaymentDeadline()) {
            throw new OrderException("This order is no longer waiting for payment. You were not charged.");
        }

        PaymentGateway.Result result = gateway.charge(share.getChargeToken(), share.getAmount(), store.currency());
        if (!result.approved()) {
            share.renewChargeToken();
            return false;
        }
        share.markPaid(result.reference(), users.getReferenceById(payerId));
        if (all.stream().allMatch(PaymentShare::isPaid)) {
            order.completeSplitPayment();
        }
        announce(order);
        return true;
    }

    @Transactional
    public void cancelIfUnpaidInTime(String number) {
        Order order = lock(number);
        if (order.getStatus() == OrderStatus.AWAITING_PAYMENT && order.isPastPaymentDeadline()) {
            moveTo(order, OrderStatus.CANCELLED);
        }
    }

    /** Empty unless the order has split payment. */
    public List<PaymentShare> sharesOf(Order order) {
        return shares.findByOrderIdOrderById(order.getId());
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
        announce(order);
    }

    private void refundIfPaid(Order order) {
        List<PaymentShare> split = shares.findByOrderIdOrderById(order.getId());
        boolean anyPaid = order.getPaymentStatus() == PaymentStatus.PAID || split.stream().anyMatch(PaymentShare::isPaid);
        if (anyPaid && gateway == null) {
            throw new OrderException("This order was paid by card, but no payment provider is configured to refund it.");
        }
        if (split.isEmpty() && anyPaid) {
            gateway.refund(order.getPaymentRef(), order.getTotal(), store.currency());
        }
        for (PaymentShare share : split) {
            if (share.isPaid()) {
                gateway.refund(share.getPaymentRef(), share.getAmount(), store.currency());
                share.setStatus(PaymentStatus.REFUNDED);
            } else {
                share.setStatus(PaymentStatus.VOID);
            }
        }
        order.setPaymentStatus(anyPaid ? PaymentStatus.REFUNDED : PaymentStatus.VOID);
    }

    private void announce(Order order) {
        if (order.getSharedCartId() != null) {
            events.publishEvent(new OrderChanged(order.getSharedCartId()));
        }
    }

    private String newNumber() {
        StringBuilder number = new StringBuilder("K-");
        for (int i = 0; i < 10; i++) {
            number.append(NUMBER_ALPHABET.charAt(random.nextInt(NUMBER_ALPHABET.length())));
        }
        return number.toString();
    }
}
