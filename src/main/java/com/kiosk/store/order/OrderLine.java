package com.kiosk.store.order;

/** Something to order, and who it is for. */
public record OrderLine(Long buyerId, Long productId, int quantity) {
}
