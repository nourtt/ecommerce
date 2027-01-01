package com.kiosk.store.shared;

import com.kiosk.store.account.StoreUser;
import com.kiosk.store.cart.CartService;
import com.kiosk.store.cart.CartView;
import com.kiosk.store.order.CheckoutForm;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderException;
import com.kiosk.store.order.OrderService;
import com.kiosk.store.order.PaymentMethod;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.UUID;
import java.util.function.Supplier;

@Controller
@RequestMapping("/shared")
class SharedCartController {
    private final SharedCartService carts;
    private final SharedCartUpdates updates;
    private final CartService ownCart;
    private final OrderService orders;

    SharedCartController(SharedCartService carts, SharedCartUpdates updates, CartService ownCart, OrderService orders) {
        this.carts = carts;
        this.updates = updates;
        this.ownCart = ownCart;
        this.orders = orders;
    }

    @GetMapping
    String list(@AuthenticationPrincipal StoreUser user, Model model) {
        model.addAttribute("memberships", carts.cartsOf(user.getId()));
        model.addAttribute("userId", user.getId());
        return "shared/index";
    }

    @PostMapping
    String create(@AuthenticationPrincipal StoreUser user, @RequestParam String name, RedirectAttributes redirect) {
        String trimmed = name.strip();
        if (trimmed.isEmpty() || trimmed.length() > 80) {
            redirect.addFlashAttribute("error", "Enter a name of up to 80 characters.");
            return "redirect:/shared";
        }
        Long id = carts.create(user.getId(), trimmed, ownCart.contents());
        ownCart.clear();
        return "redirect:/shared/" + id;
    }

    @GetMapping("/join/{token}")
    String joinPage(@AuthenticationPrincipal StoreUser user, @PathVariable String token, Model model) {
        SharedCart cart = carts.findByLink(token);
        if (carts.isMember(cart.getId(), user.getId())) {
            return "redirect:/shared/" + cart.getId();
        }
        model.addAttribute("cart", cart);
        return "shared/join";
    }

    @PostMapping("/join/{token}")
    String join(@AuthenticationPrincipal StoreUser user, @PathVariable String token, RedirectAttributes redirect) {
        try {
            return "redirect:/shared/" + carts.join(token, user.getId());
        } catch (OrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/shared";
        }
    }

    @GetMapping("/{id}")
    String show(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, Model model, HttpSession session) {
        SharedCartView view = addView(id, user, model);
        if (view.isOpen()) {
            session.setAttribute("sharedCart", id); // product pages offer this cart first
        }
        return "shared/cart";
    }

    /** Only the part of the page that changes; fetched by the script when something happens. */
    @GetMapping("/{id}/live")
    String live(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, Model model) {
        addView(id, user, model);
        return "shared/cart :: live";
    }

    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter events(@AuthenticationPrincipal StoreUser user, @PathVariable Long id) {
        if (!carts.isMember(id, user.getId())) {
            throw new SharedCartNotFoundException();
        }
        return updates.subscribe(id);
    }

    @PostMapping("/{id}/items/{itemId}")
    String setQuantity(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, @PathVariable Long itemId,
                       @RequestParam int quantity, RedirectAttributes redirect) {
        return attempt(id, redirect, () -> {
            int now = carts.setQuantity(id, user.getId(), itemId, quantity);
            return now < quantity ? "That's all we have for this cart, so your quantity is " + now + "." : null;
        });
    }

    @PostMapping("/{id}/items/{itemId}/remove")
    String remove(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, @PathVariable Long itemId,
                  RedirectAttributes redirect) {
        return attempt(id, redirect, () -> {
            carts.remove(id, user.getId(), itemId);
            return null;
        });
    }

    @PostMapping("/{id}/link")
    String renewLink(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, RedirectAttributes redirect) {
        return attempt(id, redirect, () -> {
            carts.renewLink(id, user.getId());
            return "Here's a new link. The old one no longer works.";
        });
    }

    @PostMapping("/{id}/leave")
    String leave(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, RedirectAttributes redirect) {
        try {
            carts.leave(id, user.getId());
        } catch (OrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/shared/" + id;
        }
        redirect.addFlashAttribute("notice", "You left the cart.");
        return "redirect:/shared";
    }

    @PostMapping("/{id}/delete")
    String delete(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, RedirectAttributes redirect) {
        try {
            carts.delete(id, user.getId());
        } catch (OrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/shared/" + id;
        }
        redirect.addFlashAttribute("notice", "The cart is deleted.");
        return "redirect:/shared";
    }

    @GetMapping("/{id}/checkout")
    String checkoutPage(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, Model model,
                        RedirectAttributes redirect) {
        try {
            CartView view = carts.checkoutView(id, user.getId());
            if (!view.isReadyForCheckout()) {
                return "redirect:/shared/" + id;
            }
            model.addAttribute("form", new CheckoutForm(user.getFullName(), "", "", "", "", "",
                    orders.sharedPaymentMethods().getFirst(), newToken(), view.totals().total()));
            return checkoutPage(id, view, model);
        } catch (OrderException e) { // someone opened it while the cart was already being ordered
            return "redirect:/shared/" + id;
        }
    }

    @PostMapping("/{id}/checkout")
    String checkOut(@AuthenticationPrincipal StoreUser user, @PathVariable Long id,
                    @Valid @ModelAttribute("form") CheckoutForm form, BindingResult errors, Model model,
                    RedirectAttributes redirect) {
        try {
            if (errors.hasErrors()) {
                return checkoutPage(id, carts.checkoutView(id, user.getId()), model);
            }
            Order order = carts.checkOut(id, user.getId(), form);
            redirect.addFlashAttribute("notice", order.getPaymentMethod() == PaymentMethod.SPLIT_CARD
                    ? "The items are reserved. Now everyone can pay their part." : "Thank you! The order is placed.");
            return "redirect:/shared/" + id;
        } catch (OrderException e) {
            if (orders.findByCheckoutToken(form.checkoutToken(), user.getId()).isPresent()) {
                return "redirect:/shared/" + id; // submitted twice; the first one worked
            }
            if (carts.view(id, user.getId()).isReadyForCheckout()) {
                CartView current = carts.checkoutView(id, user.getId());
                model.addAttribute("error", e.getMessage());
                model.asMap().remove(BindingResult.MODEL_KEY_PREFIX + "form");
                model.addAttribute("form", form.renewed(newToken(), current.totals().total()));
                return checkoutPage(id, current, model);
            }
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/shared/" + id;
        }
    }

    @PostMapping("/{id}/pay/{shareId}")
    String pay(@AuthenticationPrincipal StoreUser user, @PathVariable Long id, @PathVariable Long shareId,
               RedirectAttributes redirect) {
        return attempt(id, redirect, () -> {
            if (!carts.pay(id, user.getId(), shareId)) {
                throw new OrderException("Your card was declined. Try again, or ask someone else to pay this part.");
            }
            return "That part is paid. Thank you!";
        });
    }

    private String checkoutPage(Long id, CartView view, Model model) {
        model.addAttribute("cart", view);
        model.addAttribute("paymentMethods", orders.sharedPaymentMethods());
        model.addAttribute("sharedCartId", id);
        return "checkout";
    }

    private SharedCartView addView(Long id, StoreUser user, Model model) {
        SharedCartView view = carts.view(id, user.getId());
        model.addAttribute("cart", view);
        model.addAttribute("joinUrl", ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/shared/join/{token}").buildAndExpand(view.joinToken()).toUriString());
        return view;
    }

    /** Runs a change and goes back to the cart with its message, or with the reason it didn't work. */
    private static String attempt(Long id, RedirectAttributes redirect, Supplier<String> change) {
        try {
            String notice = change.get();
            if (notice != null) {
                redirect.addFlashAttribute("notice", notice);
            }
        } catch (OrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/shared/" + id;
    }

    private static String newToken() {
        return UUID.randomUUID().toString();
    }
}
