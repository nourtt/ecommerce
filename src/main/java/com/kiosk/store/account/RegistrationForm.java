package com.kiosk.store.account;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.nio.charset.StandardCharsets;

public record RegistrationForm(
        @NotBlank(message = "Enter your name") @Size(max = 120) String fullName,
        @NotBlank(message = "Enter your email") @Email(message = "Enter a valid email address") @Size(max = 254) String email,
        @NotNull @Size(min = 8, message = "Use at least 8 characters") String password) {

    /** BCrypt only accepts 72 bytes, which is fewer than 72 characters in non-Latin scripts. */
    @AssertTrue(message = "That password is too long. Use a shorter one")
    public boolean isPasswordWithinLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @Override
    public String toString() {
        return "RegistrationForm[email=" + email + "]";
    }
}
