package com.kiosk.store;

import com.kiosk.store.account.StoreUser;
import com.kiosk.store.account.User;
import com.kiosk.store.cart.Cart;
import com.kiosk.store.catalog.CatalogService;
import com.kiosk.store.catalog.Category;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.catalog.SortOption;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@StoreTest
@Import(Fixtures.class)
class StorefrontTest {
    @Autowired MockMvc mvc;
    @Autowired Fixtures fixtures;
    @Autowired OrderRepository orders;
    @Autowired CatalogService catalog;
    @Autowired ProductRepository products;

    @Test
    void publicPagesRender() throws Exception {
        for (String path : List.of("/", "/products", "/products?category=kitchen&sort=price_low", "/products/enamel-mug",
                "/cart", "/login", "/register")) {
            mvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().string(containsString("Kiosk")));
        }
        mvc.perform(get("/products/no-such-thing")).andExpect(status().isNotFound());
    }

    @Test
    void searchTreatsWildcardsAsText() throws Exception {
        mvc.perform(get("/products").param("q", "MUG")).andExpect(content().string(containsString("Enamel Mug")));
        mvc.perform(get("/products").param("q", "%")).andExpect(content().string(containsString("0 products")));
        mvc.perform(get("/products").param("q", "<script>")).andExpect(content().string(not(containsString("<script>\u201d"))));
        mvc.perform(get("/products").param("page", "-5").param("sort", "bogus")).andExpect(status().isOk());
    }

    @Test
    void searchCombinesTextCategoryAndEverySortOrder() throws Exception {
        for (SortOption sort : SortOption.values()) {
            assertThat(names(catalog.search("steel", "kitchen", sort, 0))).containsExactly("Stovetop Kettle");
            assertThat(catalog.search("steel", "no-such-category", sort, 0)).isEmpty();
        }
        assertThat(names(catalog.search("", "kitchen", SortOption.PRICE_LOW, 0)))
                .containsExactly("Enamel Mug", "Oak Chopping Board", "Stovetop Kettle");
        assertThat(names(catalog.search("steel", "", SortOption.PRICE_HIGH, 0)))
                .containsExactly("Stovetop Kettle", "Trail Water Bottle");
    }

    @Test
    void searchPagesThroughEveryMatchOnceAndSkipsHiddenProducts() {
        String word = "w" + UUID.randomUUID().toString().substring(0, 8);
        Product hidden = fixtures.product("1.00", 1);
        hidden.update(word, "x", hidden.getPrice(), 1, hidden.getCategory(), false);
        products.save(hidden);
        for (int i = 0; i < 15; i++) {
            Product product = fixtures.product("10.00", 1); // equal prices: the order must still be stable
            product.update(word.toUpperCase() + " " + i, "x", product.getPrice(), 1, product.getCategory(), true);
            products.save(product);
        }

        Page<Product> first = catalog.search(word, "", SortOption.PRICE_LOW, 0);
        Page<Product> second = catalog.search(word, "", SortOption.PRICE_LOW, 1);

        assertThat(first.getTotalElements()).isEqualTo(15);
        assertThat(first).hasSize(12);
        assertThat(second).hasSize(3);
        assertThat(names(first)).doesNotContainAnyElementsOf(names(second));
    }

    @Test
    void rareAndCommonMatchesComeBackInTheSameOrder() {
        // Search switches strategy above 1,000 matches. Both must agree on what is found and in which order.
        String word = "w" + UUID.randomUUID().toString().substring(0, 8);
        Category category = fixtures.product("1.00", 1).getCategory();
        products.saveAll(IntStream.rangeClosed(0, 1_000).mapToObj(i -> new Product(word + " " + i, word + "-" + i, "x",
                new BigDecimal(1 + i % 7), 1, null, category)).toList());

        for (SortOption sort : SortOption.values()) {
            for (Long categoryId : Arrays.asList(null, category.getId())) {
                PageRequest page = PageRequest.of(3, 12, sort.toSort());
                assertThat(products.findCommonMatches("%" + word + "%", categoryId, page)).extracting(Product::getId)
                        .hasSize(12)
                        .isEqualTo(products.findRareMatches("%" + word + "%", categoryId, page).stream().map(Product::getId).toList());
            }
        }
        Page<Product> last = catalog.search(word, "", SortOption.NAME, 83);
        assertThat(last.getTotalElements()).isEqualTo(1_001);
        assertThat(last).hasSize(5);
    }

    private static List<String> names(Page<Product> page) {
        return page.map(Product::getName).getContent();
    }

    @Test
    void theCartIsCappedAtTheStockOnHand() throws Exception {
        Product product = fixtures.product("10.00", 3);
        Cookie cart = addToCart(product, 50);
        mvc.perform(get("/cart").cookie(cart)).andExpect(content().string(containsString("$30.00")));
    }

    @Test
    void theCartOutlivesTheSessionAndIsPrivateToItsCookie() throws Exception {
        Product product = fixtures.product("10.00", 5);
        Cookie cart = addToCart(product, 2);
        assertThat(cart.isHttpOnly()).isTrue();

        // No session is shared between these requests, as after a server restart.
        mvc.perform(post("/cart/items/" + product.getId()).cookie(cart).with(csrf()).param("quantity", "3"))
                .andExpect(redirectedUrl("/cart"));
        mvc.perform(get("/cart").cookie(cart)).andExpect(content().string(containsString("$30.00")));
        mvc.perform(get("/cart")).andExpect(content().string(containsString("nothing in here yet")));
        mvc.perform(get("/cart").cookie(new Cookie(Cart.COOKIE, "' or 1=1 --"))).andExpect(status().isOk())
                .andExpect(content().string(containsString("nothing in here yet")));
    }

    @Test
    void aNewCustomerCanRegisterMidCheckoutAndOrderOnce() throws Exception {
        Product product = fixtures.product("10.00", 5);
        MockHttpSession session = new MockHttpSession();
        Cookie cart = addToCart(product, 2);

        mvc.perform(get("/checkout").session(session).cookie(cart)).andExpect(redirectedUrl("/login"));
        String email = UUID.randomUUID() + "@example.test";
        String next = mvc.perform(post("/register").session(session).with(csrf())
                        .param("fullName", "Ada Example").param("email", email.toUpperCase()).param("password", Fixtures.PASSWORD))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        assertThat(next).contains("/checkout");

        String page = mvc.perform(get("/checkout").session(session).cookie(cart)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = hidden(page, "checkoutToken");
        String total = hidden(page, "expectedTotal");
        assertThat(total).isEqualTo("26.00");

        String orderUrl = checkout(session, cart, token, total).getResponse().getRedirectedUrl();
        assertThat(orderUrl).startsWith("/orders/K-");
        assertThat(checkout(session, cart, token, total).getResponse().getRedirectedUrl()).isEqualTo(orderUrl);
        assertThat(fixtures.stockOf(product)).isEqualTo(3);

        mvc.perform(get(orderUrl).session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Ada Example")));
        mvc.perform(get("/orders").session(session)).andExpect(status().isOk())
                .andExpect(content().string(containsString("$26.00")));
        mvc.perform(get(orderUrl).with(user(new StoreUser(fixtures.customer())))).andExpect(status().isNotFound());
    }

    @Test
    void checkoutShowsWhatIsMissing() throws Exception {
        Cookie cart = addToCart(fixtures.product("10.00", 5), 1);
        User customer = fixtures.customer();
        mvc.perform(checkoutRequest(cart, UUID.randomUUID().toString(), "16.00").param("country", "")
                        .with(user(new StoreUser(customer))).with(request -> {
                            request.setParameter("city", "");
                            return request;
                        }))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Enter the city")));
        assertThat(orders.findByUserIdOrderByCreatedAtDescIdDesc(customer.getId(), PageRequest.of(0, 1))).isEmpty();
    }

    @Test
    void aPriceChangeIsShownBeforeOrdering() throws Exception {
        Product product = fixtures.product("10.00", 5);
        Cookie cart = addToCart(product, 1);
        fixtures.changePrice(product, "20.00");
        String page = mvc.perform(checkoutRequest(cart, UUID.randomUUID().toString(), "16.00")
                        .with(user(new StoreUser(fixtures.customer()))))
                .andExpect(status().isOk()).andExpect(content().string(containsString("The total changed")))
                .andReturn().getResponse().getContentAsString();
        assertThat(hidden(page, "expectedTotal")).isEqualTo("26.00");
        assertThat(page).contains("1 Test Street"); // what they typed is kept
    }

    @Test
    void registrationRejectsBadInput() throws Exception {
        User existing = fixtures.customer();
        mvc.perform(register(existing.getEmail(), Fixtures.PASSWORD))
                .andExpect(status().isOk()).andExpect(content().string(containsString("already exists")));
        mvc.perform(register("new@example.test", "short"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("at least 8")));
        mvc.perform(register("new@example.test", "пароль".repeat(10)))
                .andExpect(status().isOk()).andExpect(content().string(containsString("too long")));
    }

    @Test
    void postsWithoutACsrfTokenAreRefused() throws Exception {
        mvc.perform(post("/cart/add").param("slug", "enamel-mug")).andExpect(status().isForbidden());
    }

    /** Adds as a new visitor and returns the cookie that identifies their cart. */
    private Cookie addToCart(Product product, int quantity) throws Exception {
        return mvc.perform(post("/cart/add").with(csrf())
                        .param("slug", product.getSlug()).param("quantity", String.valueOf(quantity)))
                .andExpect(redirectedUrl("/products/" + product.getSlug()))
                .andReturn().getResponse().getCookie(Cart.COOKIE);
    }

    private MvcResult checkout(MockHttpSession session, Cookie cart, String token, String total) throws Exception {
        return mvc.perform(checkoutRequest(cart, token, total).session(session)).andExpect(status().is3xxRedirection()).andReturn();
    }

    private static MockHttpServletRequestBuilder checkoutRequest(Cookie cart, String token, String total) {
        return post("/checkout").cookie(cart).with(csrf())
                .param("recipient", "Ada Example").param("phone", "+1 555 0100").param("addressLine", "1 Test Street")
                .param("city", "Testville").param("postalCode", "12345").param("country", "Testland")
                .param("paymentMethod", "CARD").param("checkoutToken", token).param("expectedTotal", total);
    }

    private static MockHttpServletRequestBuilder register(String email, String password) {
        return post("/register").with(csrf()).param("fullName", "Someone").param("email", email).param("password", password);
    }

    private static String hidden(String html, String name) {
        Matcher matcher = Pattern.compile("name=\"" + name + "\" value=\"([^\"]*)\"").matcher(html);
        assertThat(matcher.find()).as("hidden field %s", name).isTrue();
        return matcher.group(1);
    }
}
