package com.kiosk.store.web;

import com.kiosk.store.cart.Cart;
import com.kiosk.store.catalog.CatalogService;
import com.kiosk.store.catalog.Category;
import com.kiosk.store.config.StoreProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

/** What the shared header and footer need on every page. Not applied to error pages. */
@ControllerAdvice(basePackages = "com.kiosk.store")
class GlobalModel {
    private final StoreProperties store;
    private final CatalogService catalog;
    private final Cart cart;

    GlobalModel(StoreProperties store, CatalogService catalog, Cart cart) {
        this.store = store;
        this.catalog = catalog;
        this.cart = cart;
    }

    @ModelAttribute("store")
    StoreProperties store() {
        return store;
    }

    @ModelAttribute("navCategories")
    List<Category> navCategories() {
        return catalog.categories();
    }

    @ModelAttribute("cartCount")
    int cartCount(HttpServletRequest request) {
        // Touching the cart creates a session, so don't do that for visitors who have none.
        return request.getSession(false) == null ? 0 : cart.itemCount();
    }
}
