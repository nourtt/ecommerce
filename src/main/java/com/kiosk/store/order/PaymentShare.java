package com.kiosk.store.order;

import com.kiosk.store.account.User;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/** One person's part of an order with split payment. */
@Entity
@Table(name = "payment_shares")
public class PaymentShare {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Order order;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User user;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private PaymentStatus status = PaymentStatus.PENDING;
    private String chargeToken = UUID.randomUUID().toString();
    private String paymentRef;
    @ManyToOne(fetch = FetchType.LAZY)
    private User paidBy;

    protected PaymentShare() {
    }

    PaymentShare(Order order, User user, BigDecimal amount) {
        this.order = order;
        this.user = user;
        this.amount = amount;
    }

    void markPaid(String reference, User payer) {
        this.status = PaymentStatus.PAID;
        this.paymentRef = reference;
        this.paidBy = payer;
    }

    void setStatus(PaymentStatus status) { this.status = status; }

    /** Providers replay the first answer for a repeated key, so trying again after a decline needs a new one. */
    void renewChargeToken() { this.chargeToken = UUID.randomUUID().toString(); }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public BigDecimal getAmount() { return amount; }
    public PaymentStatus getStatus() { return status; }
    public String getChargeToken() { return chargeToken; }
    public String getPaymentRef() { return paymentRef; }
    public User getPaidBy() { return paidBy; }
    public boolean isPaid() { return status == PaymentStatus.PAID; }
}
