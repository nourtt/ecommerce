package com.kiosk.store.shared;

import com.kiosk.store.account.User;
import com.kiosk.store.account.UserRepository;
import com.kiosk.store.cart.Cart;
import com.kiosk.store.cart.CartView;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.order.CheckoutForm;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderException;
import com.kiosk.store.order.OrderRepository;
import com.kiosk.store.order.OrderService;
import com.kiosk.store.order.OrderStatus;
import com.kiosk.store.order.Pricing;
import com.kiosk.store.order.Totals;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Carts that several signed-in people fill together. Everyone changes only their own lines; the
 * organizer can also remove other people's, and is the one who checks out.
 *
 * <p>Every method takes the id of the person acting and answers "not found" if they are not a member.
 */
@Service
public class SharedCartService {
    static final int MAX_MEMBERS = 20;

    private final SharedCartRepository carts;
    private final SharedCartMemberRepository members;
    private final SharedCartItemRepository items;
    private final UserRepository users;
    private final ProductRepository products;
    private final OrderRepository orders;
    private final OrderService orderService;
    private final Pricing pricing;
    private final ApplicationEventPublisher events;

    SharedCartService(SharedCartRepository carts, SharedCartMemberRepository members, SharedCartItemRepository items,
                      UserRepository users, ProductRepository products, OrderRepository orders,
                      OrderService orderService, Pricing pricing, ApplicationEventPublisher events) {
        this.carts = carts;
        this.members = members;
        this.items = items;
        this.users = users;
        this.products = products;
        this.orders = orders;
        this.orderService = orderService;
        this.pricing = pricing;
        this.events = events;
    }

    /** Starts a cart holding the given product ids and quantities, all belonging to the organizer. */
    @Transactional
    public Long create(Long userId, String name, Map<Long, Integer> contents) {
        User owner = users.getReferenceById(userId);
        SharedCart cart = carts.save(new SharedCart(name, owner));
        SharedCartMember member = members.save(new SharedCartMember(cart, owner));
        contents.forEach((productId, quantity) ->
                items.save(new SharedCartItem(member, products.getReferenceById(productId), quantity)));
        return cart.getId();
    }

    @Transactional(readOnly = true)
    public List<SharedCartMember> cartsOf(Long userId) {
        return members.findByUserIdOrderByIdDesc(userId, Limit.of(50));
    }

    /** Carts this person can add products to. */
    @Transactional(readOnly = true)
    public List<SharedCart> openCartsOf(Long userId) {
        return members.findOpen(userId).stream().map(SharedCartMember::getCart).toList();
    }

    @Transactional(readOnly = true)
    public SharedCart findByLink(String joinToken) {
        return carts.findByJoinToken(joinToken).orElseThrow(SharedCartNotFoundException::new);
    }

    public boolean isMember(Long cartId, Long userId) {
        return members.existsByCartIdAndUserId(cartId, userId);
    }

    @Transactional
    public Long join(String joinToken, Long userId) {
        Long cartId = findByLink(joinToken).getId();
        SharedCart cart = carts.lock(cartId).orElseThrow(SharedCartNotFoundException::new);
        if (isMember(cartId, userId)) {
            return cartId;
        }
        requireOpen(cartId);
        if (members.countByCartId(cartId) >= MAX_MEMBERS) {
            throw new OrderException("This cart is full. Up to " + MAX_MEMBERS + " people can share one.");
        }
        members.save(new SharedCartMember(cart, users.getReferenceById(userId)));
        changed(cartId);
        return cartId;
    }

    /** Adds to this person's own lines, up to the stock nobody in the cart has claimed. Returns how many were added. */
    @Transactional
    public int add(Long cartId, Long userId, Long productId, int quantity) {
        SharedCartMember member = lockOpen(cartId, userId);
        Product product = products.findById(productId).filter(Product::isActive)
                .orElseThrow(() -> new OrderException("That product is no longer sold."));
        SharedCartItem own = items.findByMemberIdAndProductId(member.getId(), productId).orElse(null);
        int current = own == null ? 0 : own.getQuantity();
        long unclaimed = product.getStock() - items.quantityInCart(cartId, productId);
        int added = Math.clamp(quantity, 0, (int) Math.max(0, Math.min(unclaimed, Cart.MAX_PER_PRODUCT - current)));
        if (added == 0) {
            return 0;
        }
        if (own == null) {
            items.save(new SharedCartItem(member, product, added));
        } else {
            own.setQuantity(current + added);
        }
        changed(cartId);
        return added;
    }

    /** Changes one of this person's own lines, up to the stock the others left. Returns the new quantity. */
    @Transactional
    public int setQuantity(Long cartId, Long userId, Long itemId, int quantity) {
        SharedCartMember member = lockOpen(cartId, userId);
        SharedCartItem item = items.findInCart(itemId, cartId)
                .filter(i -> i.getMember().getId().equals(member.getId()))
                .orElseThrow(SharedCartNotFoundException::new);
        long others = items.quantityInCart(cartId, item.getProduct().getId()) - item.getQuantity();
        long available = Math.max(1, item.getProduct().getStock() - others); // zero would hide the line from its owner
        item.setQuantity((int) Math.clamp(quantity, 1, Math.min(available, Cart.MAX_PER_PRODUCT)));
        changed(cartId);
        return item.getQuantity();
    }

    /** People remove their own lines; the organizer can remove anyone's. */
    @Transactional
    public void remove(Long cartId, Long userId, Long itemId) {
        SharedCartMember member = lockOpen(cartId, userId);
        items.findInCart(itemId, cartId).ifPresent(item -> { // absent when two people remove it at once
            if (!item.getMember().getId().equals(member.getId()) && !member.getCart().isOwnedBy(userId)) {
                throw new SharedCartNotFoundException();
            }
            items.delete(item);
            changed(cartId);
        });
    }

    /** Takes this person and their items out. The organizer deletes the cart instead. */
    @Transactional
    public void leave(Long cartId, Long userId) {
        SharedCartMember member = lockOpen(cartId, userId);
        if (member.getCart().isOwnedBy(userId)) {
            throw new OrderException("You started this cart, so you can delete it but not leave it.");
        }
        members.delete(member); // the database removes the items
        changed(cartId);
    }

    @Transactional
    public void delete(Long cartId, Long userId) {
        carts.delete(requireOrganizer(lockOpen(cartId, userId)));
        changed(cartId);
    }

    /** Stops the old link from working. People who already joined stay. */
    @Transactional
    public void renewLink(Long cartId, Long userId) {
        requireOrganizer(lockOpen(cartId, userId)).renewJoinToken();
        changed(cartId);
    }

    @Transactional
    public Order checkOut(Long cartId, Long userId, CheckoutForm form) {
        requireOrganizer(lockOpen(cartId, userId));
        return orderService.placeShared(userId, cartId, items.findOrderLines(cartId), form);
    }

    /** Any member can pay any part, so one person who never pays doesn't sink the order. */
    public boolean pay(Long cartId, Long userId, Long shareId) {
        if (!isMember(cartId, userId)) {
            throw new SharedCartNotFoundException();
        }
        return orderService.payShare(cartId, shareId, userId);
    }

    @Transactional(readOnly = true)
    public SharedCartView view(Long cartId, Long userId) {
        List<SharedCartMember> everyone = members.findByCartIdOrderById(cartId);
        if (everyone.stream().noneMatch(member -> member.getUser().getId().equals(userId))) {
            throw new SharedCartNotFoundException();
        }
        SharedCart cart = carts.findWithOwner(cartId).orElseThrow(SharedCartNotFoundException::new);
        Order order = orders.findFirstBySharedCartIdOrderByIdDesc(cartId)
                .flatMap(latest -> orders.findByNumber(latest.getNumber())) // again, with its items
                .orElse(null);
        boolean open = order == null || order.getStatus() == OrderStatus.CANCELLED;

        Map<Long, List<SharedCartView.Line>> lines = open ? cartLines(cartId) : orderLines(order);
        Map<Long, BigDecimal> itemTotals = new HashMap<>();
        lines.forEach((buyerId, theirs) -> itemTotals.put(buyerId,
                theirs.stream().map(SharedCartView.Line::total).reduce(BigDecimal.ZERO, BigDecimal::add)));
        Totals totals = open ? pricing.totals(itemTotals.values())
                : new Totals(order.getSubtotal(), order.getShippingFee(), order.getTotal());
        Map<Long, BigDecimal> parts = pricing.split(itemTotals, totals.shippingFee());

        List<SharedCartView.Person> people = everyone.stream().map(SharedCartMember::getUser)
                .map(user -> new SharedCartView.Person(user.getId(), user.getFullName(), user.getId().equals(userId),
                        lines.getOrDefault(user.getId(), List.of()), parts.getOrDefault(user.getId(), BigDecimal.ZERO)))
                .toList();
        return new SharedCartView(cartId, cart.getName(), cart.getJoinToken(), cart.getOwner().getFullName(),
                cart.isOwnedBy(userId), people, totals, order, order == null ? List.of() : orderService.sharesOf(order));
    }

    /** The whole cart with one line per product, for the organizer's checkout page. */
    @Transactional(readOnly = true)
    public CartView checkoutView(Long cartId, Long userId) {
        requireOrganizer(members.findByCartIdAndUserId(cartId, userId).orElseThrow(SharedCartNotFoundException::new));
        requireOpen(cartId);
        Map<Product, Integer> quantities = new LinkedHashMap<>();
        items.findByCart(cartId).forEach(item -> quantities.merge(item.getProduct(), item.getQuantity(), Integer::sum));
        List<CartView.Line> lines = quantities.entrySet().stream()
                .map(entry -> new CartView.Line(entry.getKey(), entry.getValue())).toList();
        return new CartView(lines, pricing.totals(lines.stream().map(CartView.Line::total).toList()));
    }

    private Map<Long, List<SharedCartView.Line>> cartLines(Long cartId) {
        List<SharedCartItem> all = items.findByCart(cartId);
        Map<Long, Integer> wanted = new HashMap<>(); // by product, across everyone
        all.forEach(item -> wanted.merge(item.getProduct().getId(), item.getQuantity(), Integer::sum));
        Map<Long, List<SharedCartView.Line>> lines = new HashMap<>();
        for (SharedCartItem item : all) {
            Product product = item.getProduct();
            lines.computeIfAbsent(item.getMember().getUser().getId(), id -> new ArrayList<>())
                    .add(new SharedCartView.Line(item.getId(), product.getName(), product.getSlug(), product.getImageUrl(),
                            product.getPrice(), item.getQuantity(), problem(product, wanted.get(product.getId()))));
        }
        return lines;
    }

    private static String problem(Product product, int wanted) {
        if (!product.isActive() || product.getStock() == 0) {
            return "Sold out. Remove it to check out";
        }
        return product.getStock() >= wanted ? null
                : "Only " + product.getStock() + " left, but this cart has " + wanted;
    }

    private static Map<Long, List<SharedCartView.Line>> orderLines(Order order) {
        Map<Long, List<SharedCartView.Line>> lines = new HashMap<>();
        order.getItems().forEach(item -> lines.computeIfAbsent(item.getBuyer().getId(), id -> new ArrayList<>())
                .add(new SharedCartView.Line(null, item.getProductName(), item.getProduct().getSlug(),
                        item.getProduct().getImageUrl(), item.getUnitPrice(), item.getQuantity(), null)));
        return lines;
    }

    /** Locks the cart, then checks that this person is in it and that it can still change. */
    private SharedCartMember lockOpen(Long cartId, Long userId) {
        carts.lock(cartId).orElseThrow(SharedCartNotFoundException::new);
        SharedCartMember member = members.findByCartIdAndUserId(cartId, userId)
                .orElseThrow(SharedCartNotFoundException::new);
        requireOpen(cartId);
        return member;
    }

    private void requireOpen(Long cartId) {
        if (orders.existsBySharedCartIdAndStatusNot(cartId, OrderStatus.CANCELLED)) {
            throw new OrderException("This cart is already being ordered, so it can't change now.");
        }
    }

    private static SharedCart requireOrganizer(SharedCartMember member) {
        if (!member.getCart().isOwnedBy(member.getUser().getId())) {
            throw new SharedCartNotFoundException();
        }
        return member.getCart();
    }

    private void changed(Long cartId) {
        events.publishEvent(new SharedCartChanged(cartId));
    }
}
