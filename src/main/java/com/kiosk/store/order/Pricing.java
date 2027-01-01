package com.kiosk.store.order;

import com.kiosk.store.config.StoreProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

/** The one place that turns line totals into an order total, used by both the cart and checkout. */
@Component
public class Pricing {
    private final StoreProperties store;

    public Pricing(StoreProperties store) {
        this.store = store;
    }

    public Totals totals(Collection<BigDecimal> lineTotals) {
        BigDecimal subtotal = money(lineTotals.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        boolean free = subtotal.signum() == 0 || subtotal.compareTo(store.freeShippingFrom()) >= 0;
        BigDecimal shipping = money(free ? BigDecimal.ZERO : store.shippingFee());
        return new Totals(subtotal, shipping, subtotal.add(shipping));
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
