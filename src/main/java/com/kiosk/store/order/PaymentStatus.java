package com.kiosk.store.order;

public enum PaymentStatus {
    PENDING("Not paid yet"),
    PAID("Paid"),
    REFUNDED("Refunded"),
    VOID("Not charged");

    private final String label;

    PaymentStatus(String label) { this.label = label; }

    public String getLabel() { return label; }
}
