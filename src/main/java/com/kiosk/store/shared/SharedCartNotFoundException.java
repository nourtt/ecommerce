package com.kiosk.store.shared;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Also used when the cart exists but this person is not in it, so that nobody learns which carts exist. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class SharedCartNotFoundException extends RuntimeException {
}
