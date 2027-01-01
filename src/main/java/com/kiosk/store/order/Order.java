package com.kiosk.store.order;

import com.kiosk.store.account.User;
import com.kiosk.store.catalog.Product;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String number;
    private String checkoutToken;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User user;
    @Enumerated(EnumType.STRING)
    private OrderStatus status = OrderStatus.PLACED;
    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;
    @Enumerated(EnumType.STRING)
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;
    private String paymentRef;
    @Embedded
    private ShippingAddress shippingAddress;
    private BigDecimal subtotal;
    private BigDecimal shippingFee;
    private BigDecimal total;
    private Instant createdAt = Instant.now();
    private Long sharedCartId;
    /** When a split order is cancelled unless everyone has paid. */
    private Instant paymentDeadline;
    @OneToMany(mappedBy = "order", cascade = CascadeType.PERSIST)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();

    protected Order() {
    }

    Order(String number, String checkoutToken, User user, PaymentMethod paymentMethod,
          ShippingAddress shippingAddress, Totals totals, Long sharedCartId) {
        this.number = number;
        this.checkoutToken = checkoutToken;
        this.user = user;
        this.paymentMethod = paymentMethod;
        this.shippingAddress = shippingAddress;
        this.subtotal = totals.subtotal();
        this.shippingFee = totals.shippingFee();
        this.total = totals.total();
        this.sharedCartId = sharedCartId;
    }

    void addItem(User buyer, Product product, int quantity) {
        items.add(new OrderItem(this, buyer, product, quantity));
    }

    void awaitPaymentUntil(Instant deadline) {
        this.status = OrderStatus.AWAITING_PAYMENT;
        this.paymentDeadline = deadline;
    }

    void completeSplitPayment() {
        this.status = OrderStatus.PLACED;
        this.paymentStatus = PaymentStatus.PAID;
    }

    boolean isPastPaymentDeadline() {
        return paymentDeadline != null && !Instant.now().isBefore(paymentDeadline);
    }

    void markPaid(String reference) {
        this.paymentStatus = PaymentStatus.PAID;
        this.paymentRef = reference;
    }

    void setPaymentStatus(PaymentStatus paymentStatus) { this.paymentStatus = paymentStatus; }
    void setStatus(OrderStatus status) { this.status = status; }

    public Long getId() { return id; }
    public String getNumber() { return number; }
    public User getUser() { return user; }
    public OrderStatus getStatus() { return status; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public PaymentStatus getPaymentStatus() { return paymentStatus; }
    public String getPaymentRef() { return paymentRef; }
    public ShippingAddress getShippingAddress() { return shippingAddress; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getShippingFee() { return shippingFee; }
    public BigDecimal getTotal() { return total; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getSharedCartId() { return sharedCartId; }
    public Instant getPaymentDeadline() { return paymentDeadline; }
    public List<OrderItem> getItems() { return items; }
    public boolean isCancellable() { return status.canMoveTo(OrderStatus.CANCELLED); }
}
