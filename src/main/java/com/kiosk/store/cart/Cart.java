package com.kiosk.store.cart;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Product ids and quantities held in the visitor's session. Prices and stock are always read from
 * the database when the cart is shown or ordered, never stored here.
 */
@Component
@SessionScope
public class Cart implements Serializable {
    public static final int MAX_PER_PRODUCT = 99;

    private final Map<Long, Integer> quantities = new LinkedHashMap<>();

    public synchronized int quantityOf(Long productId) {
        return quantities.getOrDefault(productId, 0);
    }

    /** Sets the quantity for a product; zero or less removes it. */
    public synchronized void set(Long productId, int quantity) {
        if (quantity <= 0) {
            quantities.remove(productId);
        } else {
            quantities.put(productId, Math.min(quantity, MAX_PER_PRODUCT));
        }
    }

    public synchronized int itemCount() {
        return quantities.values().stream().mapToInt(Integer::intValue).sum();
    }

    public synchronized Map<Long, Integer> contents() {
        return new LinkedHashMap<>(quantities);
    }

    public synchronized void clear() {
        quantities.clear();
    }
}
