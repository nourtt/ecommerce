package com.kiosk.store.order;

/** An order action that cannot go ahead. The message is written for the person using the store. */
public class OrderException extends RuntimeException {
    public OrderException(String message) {
        super(message);
    }
}
