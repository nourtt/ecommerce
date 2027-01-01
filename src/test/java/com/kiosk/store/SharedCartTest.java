package com.kiosk.store;

import com.kiosk.store.account.StoreUser;
import com.kiosk.store.account.User;
import com.kiosk.store.cart.Cart;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.order.CheckoutForm;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderException;
import com.kiosk.store.order.OrderService;
import com.kiosk.store.order.OrderStatus;
import com.kiosk.store.order.PaymentMethod;
import com.kiosk.store.order.PaymentShare;
import com.kiosk.store.order.PaymentStatus;
import com.kiosk.store.order.Pricing;
import com.kiosk.store.payment.PaymentGateway;
import com.kiosk.store.shared.SharedCartNotFoundException;
import com.kiosk.store.shared.SharedCartService;
import com.kiosk.store.shared.SharedCartView;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@StoreTest
@Import(Fixtures.class)
class SharedCartTest {
    @Autowired SharedCartService carts;
    @Autowired OrderService orders;
    @Autowired Pricing pricing;
    @Autowired Fixtures fixtures;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @MockitoBean PaymentGateway gateway;

    User ada;
    User ben;
    Product mug;
    Product pot;
    Long cart;

    /** Ada has two mugs at 10.00, Ben one pot at 7.25. With 6.00 shipping: Ada 23.00, Ben 10.25. */
    @BeforeEach
    void setUp() {
        when(gateway.charge(anyString(), any(), any()))
                .thenAnswer(call -> PaymentGateway.Result.approved("ref-" + call.getArgument(0)));
        ada = fixtures.customer();
        ben = fixtures.customer();
        mug = fixtures.product("10.00", 5);
        pot = fixtures.product("7.25", 5);
        cart = carts.create(ada.getId(), "Camping trip", Map.of(mug.getId(), 2));
        carts.join(view(ada).joinToken(), ben.getId());
        carts.add(cart, ben.getId(), pot.getId(), 1);
    }

    @Test
    void partsAlwaysAddUpToTheTotal() {
        Map<Long, BigDecimal> items = Map.of(1L, new BigDecimal("10.00"), 2L, new BigDecimal("0.01"), 3L, new BigDecimal("5"));
        assertThat(pricing.split(items, new BigDecimal("10.00"))).containsExactly(
                Map.entry(1L, new BigDecimal("13.34")), Map.entry(2L, new BigDecimal("3.34")), Map.entry(3L, new BigDecimal("8.33")));
        assertThat(pricing.split(items, new BigDecimal("0.02")).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("15.03");
        assertThat(pricing.split(Map.of(), BigDecimal.ZERO)).isEmpty();
    }

    @Test
    void theOrderIsPlacedOnlyWhenEveryonePaid() {
        Order order = checkOut();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.AWAITING_PAYMENT);
        assertThat(fixtures.stockOf(mug)).isEqualTo(3);
        assertThat(view(ada).shares()).extracting(PaymentShare::getAmount)
                .containsExactlyInAnyOrder(new BigDecimal("23.00"), new BigDecimal("10.25"));
        verify(gateway, never()).charge(any(), any(), any());

        assertThat(carts.pay(cart, ben.getId(), shareOf(ben))).isTrue();
        assertThat(view(ada).isPaying()).isTrue();
        assertThat(carts.pay(cart, ada.getId(), shareOf(ada))).isTrue();

        assertThat(view(ben).order().getStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(view(ben).order().getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(fixtures.stockOf(mug)).isEqualTo(3);
    }

    @Test
    void oneFriendCanPayForAnother() {
        checkOut();
        carts.pay(cart, ada.getId(), shareOf(ada));
        carts.pay(cart, ada.getId(), shareOf(ben));
        assertThat(view(ada).order().getStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(view(ada).shares()).allMatch(share -> share.getPaidBy().getId().equals(ada.getId()));
    }

    @Test
    void simultaneousPaymentsChargeEachPartOnceAndPlaceTheOrder() throws Exception {
        checkOut();
        Long adas = shareOf(ada);
        Long bens = shareOf(ben);
        Callable<Boolean> payAda = () -> carts.pay(cart, ada.getId(), adas);
        Callable<Boolean> payBen = () -> carts.pay(cart, ben.getId(), bens);

        assertThat(Concurrently.run(List.of(payAda, payBen, payAda, payBen, payAda, payBen))).containsOnly(true);

        verify(gateway, times(2)).charge(any(), any(), any());
        assertThat(view(ada).order().getStatus()).isEqualTo(OrderStatus.PLACED);
    }

    @Test
    void aDeclinedCardCanBeTriedAgainWithANewKey() {
        checkOut();
        when(gateway.charge(anyString(), any(), any())).thenReturn(PaymentGateway.Result.declined());
        String firstKey = share(ben).getChargeToken();
        assertThat(carts.pay(cart, ben.getId(), shareOf(ben))).isFalse();
        assertThat(share(ben).isPaid()).isFalse();
        assertThat(share(ben).getChargeToken()).isNotEqualTo(firstKey);

        when(gateway.charge(anyString(), any(), any())).thenReturn(PaymentGateway.Result.approved("ref"));
        assertThat(carts.pay(cart, ben.getId(), shareOf(ben))).isTrue();
    }

    @Test
    void missingTheDeadlineRefundsAndReopensTheCart() {
        Order order = checkOut();
        carts.pay(cart, ben.getId(), shareOf(ben));
        orders.cancelIfUnpaidInTime(order.getNumber()); // too early: nothing happens
        assertThat(view(ada).isPaying()).isTrue();

        passDeadline(order);
        assertThatThrownBy(() -> carts.pay(cart, ada.getId(), shareOf(ada))).isInstanceOf(OrderException.class);
        orders.cancelIfUnpaidInTime(order.getNumber());
        orders.cancelIfUnpaidInTime(order.getNumber());

        assertThat(share(ben).getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(share(ada).getStatus()).isEqualTo(PaymentStatus.VOID);
        verify(gateway, times(1)).refund(any(), any(), any());
        assertThat(fixtures.stockOf(mug)).isEqualTo(5);
        assertThat(view(ada).isReadyForCheckout()).isTrue();
        assertThat(checkOut().getStatus()).isEqualTo(OrderStatus.AWAITING_PAYMENT); // and it can be ordered again
    }

    @Test
    void payingWhileTheOrderIsCancelledNeverKeepsTheMoney() throws Exception {
        for (int i = 0; i < 5; i++) {
            setUp();
            Order order = checkOut();
            Long bens = shareOf(ben);
            Callable<Object> pay = () -> carts.pay(cart, ben.getId(), bens);
            Callable<Object> cancel = () -> {
                orders.cancelOwn(order.getNumber(), ada.getId());
                return "cancelled";
            };
            assertThat(Concurrently.run(List.of(pay, cancel))).contains("cancelled");
            assertThat(share(ben).getStatus()).isIn(PaymentStatus.REFUNDED, PaymentStatus.VOID);
            assertThat(fixtures.stockOf(pot)).isEqualTo(5);
        }
    }

    @Test
    void cancellingAPaidSplitOrderRefundsEveryone() {
        Order order = checkOut();
        carts.pay(cart, ada.getId(), shareOf(ada));
        carts.pay(cart, ben.getId(), shareOf(ben));
        orders.cancelOwn(order.getNumber(), ada.getId());
        assertThat(view(ada).shares()).allMatch(share -> share.getStatus() == PaymentStatus.REFUNDED);
        verify(gateway, times(2)).refund(any(), any(), any());
    }

    @Test
    void nothingChangesWhilePeopleArePaying() {
        Long item = view(ben).people().get(1).lines().getFirst().itemId();
        String link = view(ada).joinToken();
        checkOut();
        fixtures.changePrice(pot, "99.00");
        assertThatThrownBy(() -> carts.add(cart, ben.getId(), mug.getId(), 1)).isInstanceOf(OrderException.class);
        assertThatThrownBy(() -> carts.setQuantity(cart, ben.getId(), item, 2)).isInstanceOf(OrderException.class);
        assertThatThrownBy(() -> carts.leave(cart, ben.getId())).isInstanceOf(OrderException.class);
        assertThatThrownBy(() -> carts.delete(cart, ada.getId())).isInstanceOf(OrderException.class);
        assertThatThrownBy(() -> carts.join(link, fixtures.customer().getId())).isInstanceOf(OrderException.class);
        assertThatThrownBy(this::checkOut).isInstanceOf(OrderException.class);
        assertThat(view(ben).people().get(1).total()).isEqualByComparingTo("10.25");
    }

    @Test
    void peopleTouchOnlyTheirOwnLines() {
        Long adasItem = view(ada).people().getFirst().lines().getFirst().itemId();
        Long bensItem = view(ada).people().get(1).lines().getFirst().itemId();
        assertThatThrownBy(() -> carts.setQuantity(cart, ben.getId(), adasItem, 1)).isInstanceOf(SharedCartNotFoundException.class);
        assertThatThrownBy(() -> carts.remove(cart, ben.getId(), adasItem)).isInstanceOf(SharedCartNotFoundException.class);
        assertThatThrownBy(() -> carts.checkOut(cart, ben.getId(), form("33.25"))).isInstanceOf(SharedCartNotFoundException.class);
        assertThatThrownBy(() -> carts.delete(cart, ben.getId())).isInstanceOf(SharedCartNotFoundException.class);

        carts.remove(cart, ada.getId(), bensItem); // the organizer may tidy up
        assertThat(view(ada).people().get(1).lines()).isEmpty();
        carts.leave(cart, ben.getId());
        assertThat(view(ada).people()).hasSize(1);
    }

    @Test
    void everyoneTogetherCannotClaimMoreThanTheStock() throws Exception {
        List<Object> added = Concurrently.run(List.of( // Ada already has 2 of 5
                () -> carts.add(cart, ada.getId(), mug.getId(), 2), () -> carts.add(cart, ben.getId(), mug.getId(), 2),
                () -> carts.add(cart, ada.getId(), mug.getId(), 2), () -> carts.add(cart, ben.getId(), mug.getId(), 2)));
        assertThat(added.stream().mapToInt(Integer.class::cast).sum()).isEqualTo(3);
        assertThat(view(ada).isReadyForCheckout()).isTrue();
    }

    @Test
    void outsidersGetNothing() throws Exception {
        RequestPostProcessor stranger = as(fixtures.customer());
        checkOut();
        for (String path : List.of("", "/live", "/events", "/checkout")) {
            mvc.perform(get("/shared/" + cart + path).with(stranger)).andExpect(status().isNotFound());
        }
        mvc.perform(post("/shared/" + cart + "/pay/" + shareOf(ben)).with(stranger).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(get("/shared/" + cart)).andExpect(redirectedUrl("/login"));

        // A member of one cart can't pay into another by changing the address.
        Long other = carts.create(ben.getId(), "Other", Map.of());
        assertThatThrownBy(() -> carts.pay(other, ben.getId(), shareOf(ada))).isInstanceOf(RuntimeException.class);
        verify(gateway, never()).charge(any(), any(), any());
    }

    @Test
    void aReplacedLinkStopsWorking() throws Exception {
        String old = view(ada).joinToken();
        carts.renewLink(cart, ada.getId());
        mvc.perform(get("/shared/join/" + old).with(as(fixtures.customer()))).andExpect(status().isNotFound());
    }

    @Test
    void worksFromStartToFinishInTheBrowser() throws Exception {
        Cookie own = mvc.perform(post("/cart/add").with(as(ada)).with(csrf()).param("slug", mug.getSlug()))
                .andReturn().getResponse().getCookie(Cart.COOKIE);
        String url = mvc.perform(post("/shared").with(as(ada)).with(csrf()).cookie(own).param("name", "Picnic <b>"))
                .andReturn().getResponse().getRedirectedUrl();
        mvc.perform(get("/cart").cookie(own)).andExpect(content().string(containsString("nothing in here yet")));
        cart = Long.valueOf(url.substring("/shared/".length()));
        mvc.perform(get(url).with(as(ada))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Picnic &lt;b&gt;")))
                .andExpect(content().string(containsString("/shared/join/" + view(ada).joinToken())));

        String join = "/shared/join/" + view(ada).joinToken();
        mvc.perform(get(join).with(as(ben))).andExpect(status().isOk());
        mvc.perform(post(join).with(as(ben)).with(csrf())).andExpect(redirectedUrl(url));
        mvc.perform(get("/products/" + pot.getSlug()).with(as(ben))).andExpect(content().string(containsString("Picnic &lt;b&gt;")));
        mvc.perform(post("/cart/add").with(as(ben)).with(csrf()).param("slug", pot.getSlug())
                .param("sharedCart", cart.toString())).andExpect(redirectedUrl("/products/" + pot.getSlug()));

        mvc.perform(get(url + "/checkout").with(as(ada))).andExpect(status().isOk())
                .andExpect(content().string(containsString("$23.25")));
        mvc.perform(post(url + "/checkout").with(as(ada)).with(csrf())
                .param("recipient", "Ada").param("phone", "+1 555 0100").param("addressLine", "1 Secret Street")
                .param("city", "Testville").param("postalCode", "12345").param("country", "Testland")
                .param("paymentMethod", "SPLIT_CARD").param("checkoutToken", UUID.randomUUID().toString())
                .param("expectedTotal", "23.25")).andExpect(redirectedUrl(url));
        mvc.perform(get(url).with(as(ben))).andExpect(content().string(containsString("0 of 2 paid")))
                .andExpect(content().string(not(containsString("Secret Street"))));
        for (User payer : List.of(ada, ben)) {
            mvc.perform(post(url + "/pay/" + shareOf(payer)).with(as(payer)).with(csrf())).andExpect(redirectedUrl(url));
        }
        mvc.perform(get(url).with(as(ben))).andExpect(content().string(containsString("Order placed")));
        mvc.perform(get("/orders/" + view(ada).order().getNumber()).with(as(ada))).andExpect(status().isOk());
        mvc.perform(get("/shared").with(as(ben))).andExpect(content().string(containsString("Camping trip")));
    }

    @Test
    void openPagesHearAboutChanges() throws Exception {
        MvcResult page = mvc.perform(get("/shared/" + cart + "/events").with(as(ben)))
                .andExpect(request().asyncStarted()).andReturn();
        assertThat(page.getResponse().getContentAsString()).doesNotContain("changed");
        carts.add(cart, ada.getId(), pot.getId(), 1);
        for (int i = 0; i < 50 && !page.getResponse().getContentAsString().contains("changed"); i++) {
            Thread.sleep(20);
        }
        assertThat(page.getResponse().getContentAsString()).contains("event:changed");
    }

    @Test
    void anOrdinaryCheckoutCannotBeSplit() {
        assertThatThrownBy(() -> orders.place(ada.getId(), Map.of(mug.getId(), 1), form("16.00")))
                .isInstanceOf(OrderException.class).hasMessageContaining("not available");
    }

    private Order checkOut() {
        return carts.checkOut(cart, ada.getId(), form("33.25"));
    }

    private SharedCartView view(User user) {
        return carts.view(cart, user.getId());
    }

    private PaymentShare share(User user) {
        return view(ada).shares().stream().filter(s -> s.getUser().getId().equals(user.getId())).findFirst().orElseThrow();
    }

    private Long shareOf(User user) {
        return share(user).getId();
    }

    private void passDeadline(Order order) {
        jdbc.sql("update orders set payment_deadline = ? where number = ?")
                .param(OffsetDateTime.now().minusSeconds(1)).param(order.getNumber()).update();
    }

    private static RequestPostProcessor as(User user) {
        return user(new StoreUser(user));
    }

    private static CheckoutForm form(String total) {
        return new CheckoutForm("Ada Example", "+1 555 0100", "1 Test Street", "Testville", "12345", "Testland",
                PaymentMethod.SPLIT_CARD, UUID.randomUUID().toString(), new BigDecimal(total));
    }
}
