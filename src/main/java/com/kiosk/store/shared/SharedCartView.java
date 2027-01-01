package com.kiosk.store.shared;

import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderStatus;
import com.kiosk.store.order.PaymentShare;
import com.kiosk.store.order.Totals;

import java.math.BigDecimal;
import java.util.List;

/**
 * A shared cart as one member sees it. Once it is being paid for, the lines come from the order, so
 * they show the prices people agreed to.
 *
 * @param order the latest order made from this cart, or null
 */
public record SharedCartView(Long id, String name, String joinToken, String organizerName, boolean organizer,
                             List<Person> people, Totals totals, Order order, List<PaymentShare> shares) {

    /** @param total this person's items plus their part of shipping; zero if they added nothing */
    public record Person(Long userId, String name, boolean you, List<Line> lines, BigDecimal total) {
    }

    /** @param itemId null once ordered, when lines can't change any more */
    public record Line(Long itemId, String name, String slug, String imageUrl, BigDecimal unitPrice, int quantity,
                       String problem) {
        public BigDecimal total() {
            return unitPrice.multiply(BigDecimal.valueOf(quantity));
        }
    }

    public boolean isOpen() {
        return order == null || order.getStatus() == OrderStatus.CANCELLED;
    }

    public boolean isPaying() {
        return order != null && order.getStatus() == OrderStatus.AWAITING_PAYMENT;
    }

    public boolean isReopened() {
        return order != null && isOpen();
    }

    public boolean isEmpty() {
        return people.stream().allMatch(person -> person.lines().isEmpty());
    }

    public boolean isReadyForCheckout() {
        return isOpen() && !isEmpty()
                && people.stream().flatMap(person -> person.lines().stream()).allMatch(line -> line.problem() == null);
    }

    public long paidCount() {
        return shares.stream().filter(PaymentShare::isPaid).count();
    }
}
