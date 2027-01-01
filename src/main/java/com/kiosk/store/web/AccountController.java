package com.kiosk.store.web;

import com.kiosk.store.account.AccountService;
import com.kiosk.store.account.RegistrationForm;
import com.kiosk.store.account.Role;
import com.kiosk.store.account.StoreUser;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderException;
import com.kiosk.store.order.OrderNotFoundException;
import com.kiosk.store.order.OrderRepository;
import com.kiosk.store.order.OrderService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class AccountController {
    private static final int PAGE_SIZE = 20;

    private final AccountService accounts;
    private final OrderRepository orders;
    private final OrderService orderService;

    AccountController(AccountService accounts, OrderRepository orders, OrderService orderService) {
        this.accounts = accounts;
        this.orders = orders;
        this.orderService = orderService;
    }

    @GetMapping("/login")
    String login(@AuthenticationPrincipal StoreUser user) {
        return user == null ? "login" : "redirect:/";
    }

    @GetMapping("/register")
    String registerPage(@AuthenticationPrincipal StoreUser user, Model model) {
        if (user != null) {
            return "redirect:/";
        }
        model.addAttribute("form", new RegistrationForm("", "", ""));
        return "register";
    }

    @PostMapping("/register")
    String register(@Valid @ModelAttribute("form") RegistrationForm form, BindingResult errors,
                    HttpServletRequest request, HttpServletResponse response) throws ServletException {
        if (request.getUserPrincipal() != null) {
            return "redirect:/";
        }
        if (errors.hasErrors()) {
            return "register";
        }
        try {
            accounts.register(form.fullName(), form.email(), form.password(), Role.CUSTOMER);
        } catch (AccountService.EmailTakenException e) {
            errors.rejectValue("email", "taken", "An account with this email already exists. Sign in instead");
            return "register";
        }

        // Sign the new customer in and send them back to where they were heading, e.g. checkout.
        SavedRequest saved = new HttpSessionRequestCache().getRequest(request, response);
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        request.login(form.email(), form.password());
        return "redirect:" + (saved == null ? "/" : saved.getRedirectUrl());
    }

    @GetMapping("/orders")
    String orders(@AuthenticationPrincipal StoreUser user, @RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("orders", orders.findByUserIdOrderByCreatedAtDescIdDesc(user.getId(),
                PageRequest.of(Math.clamp(page, 0, 100_000), PAGE_SIZE)));
        return "orders";
    }

    @GetMapping("/orders/{number}")
    String order(@AuthenticationPrincipal StoreUser user, @PathVariable String number, Model model) {
        Order order = orders.findByNumberAndUserId(number, user.getId()).orElseThrow(OrderNotFoundException::new);
        model.addAttribute("order", order);
        model.addAttribute("shares", orderService.sharesOf(order));
        return "order";
    }

    @PostMapping("/orders/{number}/cancel")
    String cancel(@AuthenticationPrincipal StoreUser user, @PathVariable String number, RedirectAttributes redirect) {
        try {
            orderService.cancelOwn(number, user.getId());
            redirect.addFlashAttribute("notice", "Your order is cancelled.");
        } catch (OrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        redirect.addAttribute("number", number);
        return "redirect:/orders/{number}";
    }
}
