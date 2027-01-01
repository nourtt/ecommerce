package com.kiosk.store.web;

import com.kiosk.store.account.StoreUser;
import com.kiosk.store.cart.CartService;
import com.kiosk.store.catalog.CatalogService;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.order.OrderException;
import com.kiosk.store.shared.SharedCartService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
    private final SharedCartService sharedCarts;

    CartController(CartService cart, CatalogService catalog, SharedCartService sharedCarts) {
        this.cart = cart;
        this.catalog = catalog;
        this.sharedCarts = sharedCarts;
    }

    @GetMapping("/cart")
    String show(Model model) {
        model.addAttribute("cart", cart.view());
        return "cart";
    }

    /** @param sharedCart id of the shared cart to add to, or null for the visitor's own cart */
    @PostMapping("/cart/add")
    String add(@RequestParam String slug, @RequestParam(defaultValue = "1") int quantity,
               @RequestParam(required = false) Long sharedCart, @AuthenticationPrincipal StoreUser user,
               HttpServletRequest request, RedirectAttributes redirect) {
        redirect.addAttribute("slug", slug); // expanded and encoded by Spring
        String back = "redirect:/products/{slug}";
        Product product = catalog.findBySlug(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        int added;
        if (sharedCart == null) {
            added = cart.add(product, quantity);
            if (request.getSession(false) != null) {
                request.getSession().removeAttribute("sharedCart");
            }
        } else {
            if (user == null) { // signed out since the page was opened
                redirect.addFlashAttribute("error", "Sign in again to add to a shared cart.");
                return back;
            }
            try {
                added = sharedCarts.add(sharedCart, user.getId(), product.getId(), quantity);
            } catch (OrderException e) {
                redirect.addFlashAttribute("error", e.getMessage());
                return back;
            }
            request.getSession().setAttribute("sharedCart", sharedCart);
        }

        if (added == 0) {
            redirect.addFlashAttribute("error", product.isInStock()
                    ? "That cart already has all we can sell you of this one."
                    : product.getName() + " is sold out.");
        } else {
            redirect.addFlashAttribute("addedToCart", added < quantity
                    ? "Added " + added + ". That's all we have left." : "Added to the cart.");
            redirect.addFlashAttribute("cartUrl", sharedCart == null ? "/cart" : "/shared/" + sharedCart);
        }
        return back;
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
