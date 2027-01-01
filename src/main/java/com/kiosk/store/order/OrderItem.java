package com.kiosk.store.order;

import com.kiosk.store.account.User;
import com.kiosk.store.catalog.Product;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/** Copies the name and price at the time of purchase, so later catalog edits don't rewrite history. */
@Entity
@Table(name = "order_items")
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Order order;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Product product;
    /** Who it is for. Null on orders from before shared carts existed. */
    @ManyToOne(fetch = FetchType.LAZY)
    private User buyer;
    private String productName;
    private BigDecimal unitPrice;
    private int quantity;

    protected OrderItem() {
    }

    OrderItem(Order order, User buyer, Product product, int quantity) {
        this.order = order;
        this.buyer = buyer;
        this.product = product;
        this.productName = product.getName();
        this.unitPrice = product.getPrice();
        this.quantity = quantity;
    }

    public Long getId() { return id; }
    public User getBuyer() { return buyer; }
    public Product getProduct() { return product; }
    public String getProductName() { return productName; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public int getQuantity() { return quantity; }
    public BigDecimal getTotal() { return unitPrice.multiply(BigDecimal.valueOf(quantity)); }
}
