package com.kiosk.store.order;

/** Published when the order made from a shared cart is placed, partly paid, or changes status. */
public record OrderChanged(Long sharedCartId) {
}
