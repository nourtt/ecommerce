package com.kiosk.store.admin;

import com.kiosk.store.catalog.Product;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** @param version the product version the admin was looking at, used to detect conflicting edits */
public record ProductForm(
        @NotBlank(message = "Enter a name") @Size(max = 160) String name,
        @NotBlank(message = "Enter a description") @Size(max = 2000) String description,
        @NotNull(message = "Enter a price") @DecimalMin(value = "0.01", message = "The price must be more than zero")
        @Digits(integer = 8, fraction = 2, message = "Use at most two decimal places") BigDecimal price,
        @NotNull(message = "Enter the stock") @Min(value = 0, message = "Stock can't be negative") Integer stock,
        @NotNull(message = "Choose a category") Long categoryId,
        boolean active,
        long version) {

    static ProductForm empty() {
        return new ProductForm("", "", null, null, null, true, 0);
    }

    static ProductForm of(Product product) {
        return new ProductForm(product.getName(), product.getDescription(), product.getPrice(),
                product.getStock(), product.getCategory().getId(), product.isActive(), product.getVersion());
    }
}
