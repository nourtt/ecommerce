package com.kiosk.store.shared;

import com.kiosk.store.account.User;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shared_carts")
public class SharedCart {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    /** Anyone who has this can join, so it is random and can be replaced. */
    private String joinToken = UUID.randomUUID().toString();
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User owner;
    private Instant createdAt = Instant.now();

    protected SharedCart() {
    }

    SharedCart(String name, User owner) {
        this.name = name;
        this.owner = owner;
    }

    void renewJoinToken() { this.joinToken = UUID.randomUUID().toString(); }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getJoinToken() { return joinToken; }
    public User getOwner() { return owner; }
    boolean isOwnedBy(Long userId) { return owner.getId().equals(userId); }
}
