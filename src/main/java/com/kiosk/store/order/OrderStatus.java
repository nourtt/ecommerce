package com.kiosk.store.order;

public enum OrderStatus {
    /** A split order that reserves stock until everyone has paid. */
    AWAITING_PAYMENT("Waiting for payment"),
    PLACED("Placed"),
    SHIPPED("Shipped"),
    DELIVERED("Delivered"),
    CANCELLED("Cancelled");

    private final String label;

    OrderStatus(String label) { this.label = label; }

    public String getLabel() { return label; }

    public boolean canMoveTo(OrderStatus next) {
        return switch (this) {
            case AWAITING_PAYMENT -> next == CANCELLED; // becomes PLACED by being paid, never by hand
            case PLACED -> next == SHIPPED || next == CANCELLED;
            case SHIPPED -> next == DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }
}
