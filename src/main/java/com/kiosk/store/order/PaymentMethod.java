package com.kiosk.store.order;

public enum PaymentMethod {
    CARD("Card"),
    CASH_ON_DELIVERY("Cash on delivery");

    private final String label;

    PaymentMethod(String label) { this.label = label; }

    public String getLabel() { return label; }
}
