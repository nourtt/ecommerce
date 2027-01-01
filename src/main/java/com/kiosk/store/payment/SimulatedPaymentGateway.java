package com.kiosk.store.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Currency;

/** Approves everything and moves no money. Only exists in the demo profile. */
@Component
@Profile("demo")
class SimulatedPaymentGateway implements PaymentGateway {
    private static final Logger log = LoggerFactory.getLogger(SimulatedPaymentGateway.class);

    @Override
    public Result charge(String idempotencyKey, BigDecimal amount, Currency currency) {
        log.info("Simulated charge of {} {}", amount, currency);
        return Result.approved("sim_" + idempotencyKey);
    }

    @Override
    public void refund(String reference, BigDecimal amount, Currency currency) {
        log.info("Simulated refund of {} {} for {}", amount, currency, reference);
    }
}
