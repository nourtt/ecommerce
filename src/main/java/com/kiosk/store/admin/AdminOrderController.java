package com.kiosk.store.admin;

import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.config.StoreProperties;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderException;
import com.kiosk.store.order.OrderNotFoundException;
import com.kiosk.store.order.OrderRepository;
import com.kiosk.store.order.OrderService;
import com.kiosk.store.order.OrderStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;

@Controller
@RequestMapping("/admin")
class AdminOrderController {
    private final OrderRepository orders;
    private final OrderService orderService;
    private final ProductRepository products;
    private final StoreProperties store;

    AdminOrderController(OrderRepository orders, OrderService orderService, ProductRepository products,
                         StoreProperties store) {
        this.orders = orders;
        this.orderService = orderService;
        this.products = products;
        this.store = store;
    }

    @GetMapping
    String dashboard(Model model) {
        model.addAttribute("toShip", orders.countByStatus(OrderStatus.PLACED));
        model.addAttribute("inTransit", orders.countByStatus(OrderStatus.SHIPPED));
        model.addAttribute("revenue", orders.paidRevenue());
        model.addAttribute("lowStock", products.findTop10ByActiveTrueAndStockLessThanEqualOrderByStockAscNameAsc(
                store.lowStockThreshold()));
        model.addAttribute("orders", orders.findByStatusOrderByCreatedAtDescIdDesc(
                OrderStatus.PLACED, PageRequest.of(0, 10)));
        return "admin/dashboard";
    }

    @GetMapping("/orders")
    String list(@RequestParam(required = false) OrderStatus status, @RequestParam(defaultValue = "0") int page,
                Model model) {
        PageRequest request = PageRequest.of(Math.clamp(page, 0, 100_000), 25);
        model.addAttribute("orders", status == null
                ? orders.findAllByOrderByCreatedAtDescIdDesc(request)
                : orders.findByStatusOrderByCreatedAtDescIdDesc(status, request));
        model.addAttribute("status", status);
        model.addAttribute("statuses", OrderStatus.values());
        return "admin/orders";
    }

    @GetMapping("/orders/{number}")
    String detail(@PathVariable String number, Model model) {
        Order order = orders.findByNumber(number).orElseThrow(OrderNotFoundException::new);
        model.addAttribute("order", order);
        model.addAttribute("shares", orderService.sharesOf(order));
        model.addAttribute("nextStatuses", Arrays.stream(OrderStatus.values())
                .filter(order.getStatus()::canMoveTo).toList());
        return "admin/order";
    }

    @PostMapping("/orders/{number}/status")
    String changeStatus(@PathVariable String number, @RequestParam OrderStatus status, RedirectAttributes redirect) {
        try {
            orderService.changeStatus(number, status);
            redirect.addFlashAttribute("notice", "Order marked " + status.getLabel().toLowerCase() + ".");
        } catch (OrderException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        redirect.addAttribute("number", number);
        return "redirect:/admin/orders/{number}";
    }
}
