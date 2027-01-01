package com.kiosk.store.web;

import com.kiosk.store.cart.CartService;
import com.kiosk.store.catalog.CatalogService;
import com.kiosk.store.catalog.Product;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class CartController {
    private final CartService cart;
    private final CatalogService catalog;

    CartController(CartService cart, CatalogService catalog) {
        this.cart = cart;
        this.catalog = catalog;
    }

    @GetMapping("/cart")
    String show(Model model) {
        model.addAttribute("cart", cart.view());
        return "cart";
    }

    @PostMapping("/cart/add")
    String add(@RequestParam String slug, @RequestParam(defaultValue = "1") int quantity,
               RedirectAttributes redirect) {
        Product product = catalog.findBySlug(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        int added = cart.add(product, quantity);
        if (added == 0) {
            redirect.addFlashAttribute("error", product.isInStock()
                    ? "Your cart already has all we can sell you of this one."
                    : product.getName() + " is sold out.");
        } else if (added < quantity) {
            redirect.addFlashAttribute("addedToCart", "Added " + added + " to your cart. That's all we have left.");
        } else {
            redirect.addFlashAttribute("addedToCart", "Added to your cart.");
        }
        redirect.addAttribute("slug", slug); // expanded and encoded by Spring
        return "redirect:/products/{slug}";
    }

    @PostMapping("/cart/items/{productId}")
    String update(@PathVariable Long productId, @RequestParam int quantity, RedirectAttributes redirect) {
        int now = cart.update(productId, quantity);
        if (now > 0 && now < quantity) {
            redirect.addFlashAttribute("notice", "We only have " + now + " of those, so that's what's in your cart.");
        }
        return "redirect:/cart";
    }

    @PostMapping("/cart/items/{productId}/remove")
    String remove(@PathVariable Long productId) {
        cart.remove(productId);
        return "redirect:/cart";
    }
}
