package com.kiosk.store.payment;

import java.math.BigDecimal;
import java.util.Currency;

/**
 * Takes card payments. Implement this against a real provider (Stripe, Adyen, Kaspi, ...) and
 * register it as a bean to offer card payment at checkout. Without a bean, the store only offers
 * cash on delivery.
 */
public interface PaymentGateway {

    /**
     * Charges the customer.
     *
     * @param idempotencyKey unique per checkout. Pass it to the provider so that a retry never
     *                       charges twice
     */
    Result charge(String idempotencyKey, BigDecimal amount, Currency currency);

    /** Refunds a charge in full. Must be safe to repeat; throws if the provider refuses. */
    void refund(String reference, BigDecimal amount, Currency currency);

    record Result(boolean approved, String reference) {
        public static Result approved(String reference) {
            return new Result(true, reference);
        }

        public static Result declined() {
            return new Result(false, null);
        }
    }
}
