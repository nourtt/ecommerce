package com.kiosk.store.account;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class AccountService implements UserDetailsService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public AccountService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return users.findByEmail(normalize(email))
                .map(StoreUser::new)
                .orElseThrow(() -> new UsernameNotFoundException("No such account"));
    }

    public User register(String fullName, String email, String password, Role role) {
        String normalized = normalize(email);
        if (users.existsByEmail(normalized)) {
            throw new EmailTakenException();
        }
        try {
            return users.saveAndFlush(
                    new User(normalized, passwordEncoder.encode(password), fullName.strip(), role));
        } catch (DataIntegrityViolationException e) {
            // Two registrations for the same address arrived together; the unique key picked one.
            throw new EmailTakenException();
        }
    }

    public boolean exists(String email) {
        return users.existsByEmail(normalize(email));
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public static class EmailTakenException extends RuntimeException {
    }
}
