package com.kiosk.store.order;

import jakarta.persistence.Embeddable;

@Embeddable
public record ShippingAddress(String recipient, String phone, String addressLine, String city,
                              String postalCode, String country) {
}
