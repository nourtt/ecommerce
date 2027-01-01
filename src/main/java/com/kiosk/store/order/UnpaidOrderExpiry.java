package com.kiosk.store.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** Cancels split orders that were not fully paid in time, which refunds whoever did pay. */
@Component
class UnpaidOrderExpiry {
    private static final Logger log = LoggerFactory.getLogger(UnpaidOrderExpiry.class);

    private final OrderRepository orders;
    private final OrderService service;

    UnpaidOrderExpiry(OrderRepository orders, OrderService service) {
        this.orders = orders;
        this.service = service;
    }

    @Scheduled(fixedDelayString = "PT1M")
    void run() {
        for (String number : orders.findNumbersPastDeadline(Instant.now())) {
            try {
                service.cancelIfUnpaidInTime(number);
            } catch (RuntimeException e) {
                // For example, the payment provider is down. One order must not hold up the rest.
                log.error("Could not cancel unpaid order {}; trying again in a minute", number, e);
            }
        }
    }
}
