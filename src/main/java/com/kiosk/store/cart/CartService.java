package com.kiosk.store.cart;

import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.order.Pricing;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CartService {
    private final Cart cart;
    private final ProductRepository products;
    private final Pricing pricing;

    public CartService(Cart cart, ProductRepository products, Pricing pricing) {
        this.cart = cart;
        this.products = products;
        this.pricing = pricing;
    }

    public CartView view() {
        Map<Long, Integer> contents = cart.contents();
        Map<Long, Product> byId = products.findByIdIn(contents.keySet()).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        List<CartView.Line> lines = contents.entrySet().stream()
                .filter(entry -> byId.containsKey(entry.getKey()))
                .map(entry -> new CartView.Line(byId.get(entry.getKey()), entry.getValue()))
                .toList();
        return new CartView(lines, pricing.totals(lines.stream().map(CartView.Line::total).toList()));
    }

    /** Adds to what is already in the cart, up to the stock on hand. Returns how many were added. */
    public int add(Product product, int quantity) {
        int current = cart.quantityOf(product.getId());
        int limit = Math.min(product.getStock(), Cart.MAX_PER_PRODUCT);
        int added = Math.clamp(quantity, 0, Math.max(0, limit - current));
        if (added > 0) {
            cart.set(product.getId(), current + added);
        }
        return added;
    }

    /** Changes the quantity of something already in the cart. Returns the quantity now in the cart. */
    public int update(Long productId, int quantity) {
        if (cart.quantityOf(productId) == 0) {
            return 0;
        }
        int stock = products.findById(productId).map(Product::getStock).orElse(0);
        cart.set(productId, Math.min(quantity, stock));
        return cart.quantityOf(productId);
    }

    public void remove(Long productId) {
        cart.set(productId, 0);
    }

    public Map<Long, Integer> contents() {
        return cart.contents();
    }

    public void clear() {
        cart.clear();
    }
}
