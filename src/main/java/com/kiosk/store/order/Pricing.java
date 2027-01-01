package com.kiosk.store.order;

import com.kiosk.store.config.StoreProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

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

    /**
     * What each person owes: their own items plus an even part of shipping. Cents that don't divide
     * evenly go to the first people by id, so the parts always add up to the order total.
     */
    public SortedMap<Long, BigDecimal> split(Map<Long, BigDecimal> itemTotals, BigDecimal shippingFee) {
        SortedMap<Long, BigDecimal> parts = new TreeMap<>(itemTotals);
        if (parts.isEmpty()) {
            return parts;
        }
        BigDecimal cent = new BigDecimal("0.01");
        BigDecimal each = shippingFee.divide(BigDecimal.valueOf(parts.size()), 2, RoundingMode.DOWN);
        int leftover = shippingFee.subtract(each.multiply(BigDecimal.valueOf(parts.size())))
                .divide(cent, 0, RoundingMode.UNNECESSARY).intValueExact();
        int position = 0;
        for (Map.Entry<Long, BigDecimal> part : parts.entrySet()) {
            BigDecimal shipping = position++ < leftover ? each.add(cent) : each;
            part.setValue(money(part.getValue()).add(shipping));
        }
        return parts;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
