package com.kiosk.store.shared;

import com.kiosk.store.catalog.Product;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "shared_cart_items")
public class SharedCartItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private SharedCartMember member;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Product product;
    private int quantity;

    protected SharedCartItem() {
    }

    SharedCartItem(SharedCartMember member, Product product, int quantity) {
        this.member = member;
        this.product = product;
        this.quantity = quantity;
    }

    void setQuantity(int quantity) { this.quantity = quantity; }

    public Long getId() { return id; }
    public SharedCartMember getMember() { return member; }
    public Product getProduct() { return product; }
    public int getQuantity() { return quantity; }
}
