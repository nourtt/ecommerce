package com.kiosk.store.cart;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The current visitor's own cart: product ids and quantities in the database, found by a random token
 * in a cookie. It survives restarts and works before signing in. Prices and stock are always read from
 * the products when the cart is shown or ordered, never stored here.
 */
@Component
public class Cart {
    public static final int MAX_PER_PRODUCT = 99;
    public static final String COOKIE = "cart";
    private static final Duration LIFETIME = Duration.ofDays(30);
    private static final Pattern TOKEN = Pattern.compile("[0-9a-f-]{36}");

    private final JdbcClient jdbc;
    private final HttpServletRequest request;
    private final HttpServletResponse response;
    private final boolean secureCookie;

    Cart(JdbcClient jdbc, HttpServletRequest request, HttpServletResponse response,
         @Value("${server.servlet.session.cookie.secure:true}") boolean secureCookie) {
        this.jdbc = jdbc;
        this.request = request;
        this.response = response;
        this.secureCookie = secureCookie;
    }

    public int quantityOf(Long productId) {
        return contents().getOrDefault(productId, 0);
    }

    public int itemCount() {
        return contents().values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Product ids and quantities, in the order they were added. */
    public Map<Long, Integer> contents() {
        Map<Long, Integer> contents = new LinkedHashMap<>();
        String token = token();
        if (token != null) {
            jdbc.sql("select product_id, quantity from cart_items where cart_token = ? order by added_at, product_id")
                    .param(token)
                    .query(row -> {
                        contents.put(row.getLong("product_id"), row.getInt("quantity"));
                    });
        }
        return contents;
    }

    /** Sets the quantity for a product; zero or less removes it. */
    public void set(Long productId, int quantity) {
        if (quantity <= 0) {
            jdbc.sql("delete from cart_items where cart_token = ? and product_id = ?")
                    .param(token()).param(productId).update();
            return;
        }
        String token = tokenForWriting();
        int capped = Math.min(quantity, MAX_PER_PRODUCT);
        if (update(token, productId, capped) == 0) {
            try {
                OffsetDateTime now = OffsetDateTime.now();
                jdbc.sql("insert into cart_items (cart_token, product_id, quantity, added_at, updated_at) values (?, ?, ?, ?, ?)")
                        .param(token).param(productId).param(capped).param(now).param(now).update();
            } catch (DuplicateKeyException e) {
                update(token, productId, capped); // another tab added the same product just now
            }
        }
    }

    public void clear() {
        jdbc.sql("delete from cart_items where cart_token = ?").param(token()).update();
    }

    @Scheduled(fixedDelayString = "PT6H")
    void deleteAbandoned() {
        jdbc.sql("delete from cart_items where updated_at < ?").param(OffsetDateTime.now().minus(LIFETIME)).update();
    }

    private int update(String token, Long productId, int quantity) {
        return jdbc.sql("update cart_items set quantity = ?, updated_at = ? where cart_token = ? and product_id = ?")
                .param(quantity).param(OffsetDateTime.now()).param(token).param(productId).update();
    }

    /** Null when this visitor has no cart yet. */
    private String token() {
        if (request.getAttribute(COOKIE) instanceof String created) {
            return created;
        }
        Cookie cookie = WebUtils.getCookie(request, COOKIE);
        return cookie != null && TOKEN.matcher(cookie.getValue()).matches() ? cookie.getValue() : null;
    }

    private String tokenForWriting() {
        String token = token();
        if (token == null) {
            token = UUID.randomUUID().toString();
        }
        request.setAttribute(COOKIE, token);
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, token)
                .path("/").maxAge(LIFETIME).httpOnly(true).secure(secureCookie).sameSite("Lax").build().toString());
        return token;
    }
}
