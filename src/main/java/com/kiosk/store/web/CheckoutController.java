package com.kiosk.store.web;

import com.kiosk.store.account.StoreUser;
import com.kiosk.store.cart.CartService;
import com.kiosk.store.cart.CartView;
import com.kiosk.store.order.CheckoutForm;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderException;
import com.kiosk.store.order.OrderService;
import com.kiosk.store.order.PaymentMethod;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Controller
class CheckoutController {
    private final CartService cart;
    private final OrderService orders;

    CheckoutController(CartService cart, OrderService orders) {
        this.cart = cart;
        this.orders = orders;
    }

    @GetMapping("/checkout")
    String show(@AuthenticationPrincipal StoreUser user, Model model) {
        CartView view = cart.view();
        if (!view.isReadyForCheckout()) {
            return "redirect:/cart";
        }
        PaymentMethod preferred = orders.paymentMethods().getFirst();
        return page(new CheckoutForm(user.getFullName(), "", "", "", "", "", preferred, newToken(),
                view.totals().total()), view, model);
    }

    @PostMapping("/checkout")
    String place(@AuthenticationPrincipal StoreUser user,
                 @Valid @ModelAttribute("form") CheckoutForm form, BindingResult errors,
                 Model model, RedirectAttributes redirect) {
        Optional<Order> existing = alreadyPlaced(form, user);
        if (existing.isPresent()) {
            return "redirect:/orders/" + existing.get().getNumber();
        }

        CartView view = cart.view();
        if (!view.isReadyForCheckout()) {
            return "redirect:/cart";
        }
        if (errors.hasErrors()) {
            return page(null, view, model);
        }

        Map<Long, Integer> ordered = cart.contents();
        try {
            Order order = orders.place(user.getId(), ordered, form);
            cart.clear();
            redirect.addFlashAttribute("notice", "Thank you! Your order is placed.");
            return "redirect:/orders/" + order.getNumber();
        } catch (OrderException e) {
            CartView current = cart.view();
            if (!current.isReadyForCheckout()) {
                redirect.addFlashAttribute("error", e.getMessage());
                return "redirect:/cart";
            }
            model.addAttribute("error", e.getMessage());
            model.asMap().remove(BindingResult.MODEL_KEY_PREFIX + "form");
            return page(form.renewed(newToken(), current.totals().total()), current, model);
        } catch (DataIntegrityViolationException e) {
            // The same form was submitted twice at once and the other request won.
            return alreadyPlaced(form, user)
                    .map(order -> "redirect:/orders/" + order.getNumber())
                    .orElseThrow(() -> e);
        }
    }

    private Optional<Order> alreadyPlaced(CheckoutForm form, StoreUser user) {
        return form.checkoutToken() == null
                ? Optional.empty()
                : orders.findByCheckoutToken(form.checkoutToken(), user.getId());
    }

    private String page(CheckoutForm form, CartView view, Model model) {
        if (form != null) {
            model.addAttribute("form", form);
        }
        model.addAttribute("cart", view);
        model.addAttribute("paymentMethods", orders.paymentMethods());
        return "checkout";
    }

    private static String newToken() {
        return UUID.randomUUID().toString();
    }
}
