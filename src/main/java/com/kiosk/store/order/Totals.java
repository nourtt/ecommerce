package com.kiosk.store.order;

import java.math.BigDecimal;

public record Totals(BigDecimal subtotal, BigDecimal shippingFee, BigDecimal total) {
    public boolean isShippingFree() {
        return shippingFee.signum() == 0;
    }
}
