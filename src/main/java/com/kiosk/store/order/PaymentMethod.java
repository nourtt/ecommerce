package com.kiosk.store.order;

public enum PaymentMethod {
    CARD("Card"),
    /** Shared carts only. */
    SPLIT_CARD("Split, everyone pays their own part by card"),
    CASH_ON_DELIVERY("Cash on delivery");

    private final String label;

    PaymentMethod(String label) { this.label = label; }

    public String getLabel() { return label; }
}
