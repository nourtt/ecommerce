package com.kiosk.store.cart;

import com.kiosk.store.catalog.Product;
import com.kiosk.store.order.Totals;

import java.math.BigDecimal;
import java.util.List;

public record CartView(List<Line> lines, Totals totals) {

    public record Line(Product product, int quantity) {
        public BigDecimal total() {
            return product.getPrice().multiply(BigDecimal.valueOf(quantity));
        }

        public boolean available() {
            return product.isActive() && product.getStock() >= quantity;
        }

        /** Null when the line can be ordered as it is. */
        public String problem() {
            if (available()) {
                return null;
            }
            if (!product.isActive() || product.getStock() == 0) {
                return "Sold out. Remove it to check out";
            }
            return "Only " + product.getStock() + " left. Lower the quantity to check out";
        }
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }

    public boolean isReadyForCheckout() {
        return !lines.isEmpty() && lines.stream().allMatch(Line::available);
    }
}
