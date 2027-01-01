package com.kiosk.store.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Currency;
import java.util.Locale;

@Validated
@ConfigurationProperties("store")
public record StoreProperties(
        @NotBlank String name,
        @NotNull Currency currency,
        @NotNull Locale locale,
        @NotNull @PositiveOrZero BigDecimal shippingFee,
        @NotNull @PositiveOrZero BigDecimal freeShippingFrom,
        @Min(0) int lowStockThreshold,
        @NotNull Duration splitPaymentWindow,
        @NotNull Path uploadDir,
        Credentials admin,
        Credentials demoCustomer) {

    public record Credentials(String email, String password) {
        public boolean isComplete() {
            return email != null && !email.isBlank() && password != null && !password.isBlank();
        }
    }
}
