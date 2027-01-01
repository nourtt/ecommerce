package com.kiosk.store.config;

import com.kiosk.store.account.AccountService;
import com.kiosk.store.account.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Creates the first administrator from configuration. Never changes an account that exists. */
@Component
class AdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final StoreProperties store;
    private final AccountService accounts;

    AdminBootstrap(StoreProperties store, AccountService accounts) {
        this.store = store;
        this.accounts = accounts;
    }

    @Override
    public void run(ApplicationArguments args) {
        StoreProperties.Credentials admin = store.admin();
        if (admin == null || !admin.isComplete() || accounts.exists(admin.email())) {
            return;
        }
        accounts.register("Store admin", admin.email(), admin.password(), Role.ADMIN);
        log.info("Created the administrator account");
    }
}
