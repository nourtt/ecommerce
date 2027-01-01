package com.kiosk.store;

import com.kiosk.store.account.AccountService;
import com.kiosk.store.account.Role;
import com.kiosk.store.account.User;
import com.kiosk.store.catalog.Category;
import com.kiosk.store.catalog.CategoryRepository;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import org.springframework.boot.test.context.TestComponent;

import java.math.BigDecimal;
import java.util.UUID;

@TestComponent
class Fixtures {
    static final String PASSWORD = "test-password";

    private final AccountService accounts;
    private final ProductRepository products;
    private final CategoryRepository categories;

    Fixtures(AccountService accounts, ProductRepository products, CategoryRepository categories) {
        this.accounts = accounts;
        this.products = products;
        this.categories = categories;
    }

    User customer() {
        return accounts.register("Test Customer", UUID.randomUUID() + "@example.test", PASSWORD, Role.CUSTOMER);
    }

    Product product(String price, int stock) {
        String unique = UUID.randomUUID().toString();
        Category category = categories.save(new Category("Category " + unique, "category-" + unique));
        return products.save(new Product("Product " + unique, "product-" + unique, "A test product",
                new BigDecimal(price), stock, null, category));
    }

    int stockOf(Product product) {
        return products.findById(product.getId()).orElseThrow().getStock();
    }

    void changePrice(Product product, String price) {
        Product current = products.findWithCategory(product.getId()).orElseThrow();
        current.update(current.getName(), current.getDescription(), new BigDecimal(price), current.getStock(),
                current.getCategory(), true);
        products.save(current);
    }
}
