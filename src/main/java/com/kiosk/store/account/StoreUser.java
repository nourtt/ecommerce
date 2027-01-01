package com.kiosk.store.account;

import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

/** The signed-in user as Spring Security sees it, with the database id attached. */
public class StoreUser extends org.springframework.security.core.userdetails.User {
    private final Long id;
    private final String fullName;

    public StoreUser(User user) {
        super(user.getEmail(), user.getPasswordHash(),
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
        this.id = user.getId();
        this.fullName = user.getFullName();
    }

    public Long getId() { return id; }
    public String getFullName() { return fullName; }
}
