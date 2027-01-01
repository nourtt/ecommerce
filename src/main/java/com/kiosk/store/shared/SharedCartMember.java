package com.kiosk.store.shared;

import com.kiosk.store.account.User;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "shared_cart_members")
public class SharedCartMember {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private SharedCart cart;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User user;

    protected SharedCartMember() {
    }

    SharedCartMember(SharedCart cart, User user) {
        this.cart = cart;
        this.user = user;
    }

    public Long getId() { return id; }
    public SharedCart getCart() { return cart; }
    public User getUser() { return user; }
}
