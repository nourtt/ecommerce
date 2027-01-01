package com.kiosk.store;

import com.kiosk.store.account.Role;
import com.kiosk.store.account.StoreUser;
import com.kiosk.store.account.User;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.order.CheckoutForm;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderRepository;
import com.kiosk.store.order.OrderService;
import com.kiosk.store.order.OrderStatus;
import com.kiosk.store.order.PaymentMethod;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@StoreTest
@Import(Fixtures.class)
class AdminTest {
    @Autowired MockMvc mvc;
    @Autowired Fixtures fixtures;
    @Autowired ProductRepository products;
    @Autowired OrderRepository orders;
    @Autowired OrderService orderService;

    private final RequestPostProcessor admin =
            user(new StoreUser(new User("boss@example.test", "x", "Boss", Role.ADMIN)));

    @Test
    void onlyAdminsGetIn() throws Exception {
        mvc.perform(get("/admin")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/admin").with(user(new StoreUser(fixtures.customer())))).andExpect(status().isForbidden());
        mvc.perform(post("/admin/categories").param("name", "Sneaky").with(csrf())
                .with(user(new StoreUser(fixtures.customer())))).andExpect(status().isForbidden());
    }

    @Test
    void pagesRender() throws Exception {
        Order order = order(fixtures.product("10.00", 2));
        for (String path : List.of("/admin", "/admin/orders", "/admin/orders?status=PLACED", "/admin/products",
                "/admin/products/new", "/admin/categories", "/admin/orders/" + order.getNumber())) {
            mvc.perform(get(path).with(admin)).andExpect(status().isOk());
        }
    }

    @Test
    void addsAProductWithAPhoto() throws Exception {
        Long categoryId = fixtures.product("1.00", 1).getCategory().getId();
        String name = "Чайник " + UUID.randomUUID();
        mvc.perform(productForm("/admin/products", name, "49.90", 7, categoryId, 0)
                        .file(new MockMultipartFile("image", "photo.png", "image/png", png())))
                .andExpect(redirectedUrl("/admin/products"));

        Product saved = products.findAll().stream().filter(p -> p.getName().equals(name)).findFirst().orElseThrow();
        assertThat(saved.getPrice()).isEqualByComparingTo("49.90");
        assertThat(saved.getImageUrl()).matches("/uploads/[0-9a-f-]{36}\\.png");
        mvc.perform(get(saved.getImageUrl())).andExpect(status().isOk());
        mvc.perform(get("/products/{slug}", saved.getSlug())).andExpect(status().isOk());
        mvc.perform(post("/cart/add").with(csrf()).param("slug", saved.getSlug()))
                .andExpect(redirectedUrl("/products/" + java.net.URLEncoder.encode(saved.getSlug(), StandardCharsets.UTF_8)));
    }

    @Test
    void refusesFilesThatOnlyClaimToBeImages() throws Exception {
        Long categoryId = fixtures.product("1.00", 1).getCategory().getId();
        long before = products.count();
        mvc.perform(productForm("/admin/products", "Fake", "5.00", 1, categoryId, 0)
                        .file(new MockMultipartFile("image", "photo.png", "image/png", "<script>alert(1)</script>".getBytes())))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Choose a JPEG or PNG image.")));
        assertThat(products.count()).isEqualTo(before);
    }

    @Test
    void invalidProductsAreExplained() throws Exception {
        Long categoryId = fixtures.product("1.00", 1).getCategory().getId();
        mvc.perform(productForm("/admin/products", "Thing", "-1", 1, categoryId, 0))
                .andExpect(status().isOk()).andExpect(content().string(containsString("more than zero")));
    }

    @Test
    void anEditDoesNotUndoASaleMadeMeanwhile() throws Exception {
        Product product = fixtures.product("10.00", 5);
        order(product); // sells one after the admin opened the form

        mvc.perform(productForm("/admin/products/" + product.getId(), "Renamed", "10.00", 5,
                        product.getCategory().getId(), product.getVersion()))
                .andExpect(redirectedUrl("/admin/products/" + product.getId()));

        assertThat(fixtures.stockOf(product)).isEqualTo(4);
        assertThat(products.findById(product.getId()).orElseThrow().getName()).isNotEqualTo("Renamed");
    }

    @Test
    void uncheckingTheBoxHidesAProduct() throws Exception {
        Product product = fixtures.product("10.00", 5);
        mvc.perform(multipart("/admin/products/" + product.getId()).param("name", "Hidden").param("description", "x")
                        .param("price", "10.00").param("stock", "5").param("_active", "on")
                        .param("categoryId", product.getCategory().getId().toString())
                        .param("version", String.valueOf(product.getVersion())).with(csrf()).with(admin))
                .andExpect(redirectedUrl("/admin/products"));
        mvc.perform(get("/products/" + product.getSlug())).andExpect(status().isNotFound());
    }

    @Test
    void movesAnOrderAlongOnlyInOrder() throws Exception {
        Order order = order(fixtures.product("10.00", 2));
        move(order, OrderStatus.DELIVERED);
        assertThat(statusOf(order)).isEqualTo(OrderStatus.PLACED);
        move(order, OrderStatus.SHIPPED);
        move(order, OrderStatus.DELIVERED);
        assertThat(statusOf(order)).isEqualTo(OrderStatus.DELIVERED);
    }

    private void move(Order order, OrderStatus next) throws Exception {
        mvc.perform(post("/admin/orders/" + order.getNumber() + "/status").param("status", next.name())
                .with(csrf()).with(admin)).andExpect(redirectedUrl("/admin/orders/" + order.getNumber()));
    }

    private OrderStatus statusOf(Order order) {
        return orders.findByNumber(order.getNumber()).orElseThrow().getStatus();
    }

    private Order order(Product product) {
        return orderService.place(fixtures.customer().getId(), Map.of(product.getId(), 1),
                new CheckoutForm("Test Customer", "+1 555 0100", "1 Test Street", "Testville", "12345", "Testland",
                        PaymentMethod.CARD, UUID.randomUUID().toString(), new BigDecimal("16.00")));
    }

    private MockMultipartHttpServletRequestBuilder productForm(String url, String name, String price, int stock,
                                                               Long categoryId, long version) {
        MockMultipartHttpServletRequestBuilder request = multipart(url);
        request.param("name", name).param("description", "Description").param("price", price)
                .param("stock", String.valueOf(stock)).param("categoryId", categoryId.toString())
                .param("active", "true").param("version", String.valueOf(version)).with(csrf()).with(admin);
        return request;
    }

    private static byte[] png() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
