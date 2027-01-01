package com.kiosk.store.order;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * @param checkoutToken generated when the page is shown; submitting it twice yields one order
 * @param expectedTotal the total the customer saw, so a price change is never charged silently
 */
public record CheckoutForm(
        @NotBlank(message = "Enter the recipient's name") @Size(max = 120) String recipient,
        @NotBlank(message = "Enter a phone number for the courier")
        @Pattern(regexp = "|[+0-9 ()-]{5,30}", message = "Use digits, spaces, + ( ) and - only") String phone,
        @NotBlank(message = "Enter the street address") @Size(max = 200) String addressLine,
        @NotBlank(message = "Enter the city") @Size(max = 100) String city,
        @NotBlank(message = "Enter the postal code") @Size(max = 20) String postalCode,
        @NotBlank(message = "Enter the country") @Size(max = 80) String country,
        @NotNull(message = "Choose how to pay") PaymentMethod paymentMethod,
        @NotNull @Pattern(regexp = "[0-9a-f-]{36}") String checkoutToken,
        @NotNull BigDecimal expectedTotal) {

    ShippingAddress toAddress() {
        return new ShippingAddress(recipient.strip(), phone.strip(), addressLine.strip(), city.strip(),
                postalCode.strip(), country.strip());
    }

    public CheckoutForm renewed(String token, BigDecimal total) {
        return new CheckoutForm(recipient, phone, addressLine, city, postalCode, country, paymentMethod,
                token, total);
    }
}
