package com.kiosk.store.web;

import com.kiosk.store.account.StoreUser;
import com.kiosk.store.catalog.CatalogService;
import com.kiosk.store.catalog.Category;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.SortOption;
import com.kiosk.store.shared.SharedCartService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Controller
class CatalogController {
    private final CatalogService catalog;
    private final SharedCartService sharedCarts;

    CatalogController(CatalogService catalog, SharedCartService sharedCarts) {
        this.catalog = catalog;
        this.sharedCarts = sharedCarts;
    }

    @GetMapping("/")
    String home(Model model) {
        model.addAttribute("products", catalog.newest());
        return "home";
    }

    @GetMapping("/products")
    String list(@RequestParam(defaultValue = "") String q,
                @RequestParam(defaultValue = "") String category,
                @RequestParam(defaultValue = "") String sort,
                @RequestParam(defaultValue = "0") int page,
                Model model) {
        SortOption sortOption = SortOption.parse(sort);
        String heading = catalog.categories().stream()
                .filter(c -> c.getSlug().equals(category)).map(Category::getName)
                .findFirst().orElse("All products");
        model.addAttribute("heading", heading);
        model.addAttribute("results", catalog.search(q, category, sortOption, page));
        model.addAttribute("q", q.strip());
        model.addAttribute("category", category);
        model.addAttribute("sort", sortOption);
        model.addAttribute("sortOptions", SortOption.values());
        return "products";
    }

    @GetMapping("/products/{slug}")
    String detail(@PathVariable String slug, @AuthenticationPrincipal StoreUser user,
                  @SessionAttribute(required = false) Long sharedCart, Model model) {
        Product product = catalog.findBySlug(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("product", product);
        model.addAttribute("related", catalog.related(product));
        model.addAttribute("sharedCarts", user == null ? List.of() : sharedCarts.openCartsOf(user.getId()));
        model.addAttribute("selectedCart", sharedCart);
        return "product";
    }
}
