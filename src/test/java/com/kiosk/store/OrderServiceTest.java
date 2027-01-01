package com.kiosk.store;

import com.kiosk.store.account.User;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.order.CheckoutForm;
import com.kiosk.store.order.Order;
import com.kiosk.store.order.OrderException;
import com.kiosk.store.order.OrderNotFoundException;
import com.kiosk.store.order.OrderRepository;
import com.kiosk.store.order.OrderService;
import com.kiosk.store.order.OrderStatus;
import com.kiosk.store.order.PaymentMethod;
import com.kiosk.store.order.PaymentStatus;
import com.kiosk.store.payment.PaymentGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@StoreTest
@Import(Fixtures.class)
class OrderServiceTest {
    @Autowired OrderService service;
    @Autowired OrderRepository orders;
    @Autowired Fixtures fixtures;
    @MockitoBean PaymentGateway gateway;

    User customer;

    @BeforeEach
    void setUp() {
        customer = fixtures.customer();
        when(gateway.charge(anyString(), any(), any())).thenReturn(PaymentGateway.Result.approved("ref-1"));
    }

    @Test
    void placesAPaidOrderAndTakesStock() {
        Product mug = fixtures.product("10.00", 5);
        Product pot = fixtures.product("7.25", 5);

        Order placed = service.place(customer.getId(), Map.of(mug.getId(), 2, pot.getId(), 1), form(PaymentMethod.CARD, "33.25"));

        Order order = orders.findByNumber(placed.getNumber()).orElseThrow();
        assertThat(order.getSubtotal()).isEqualByComparingTo("27.25");
        assertThat(order.getShippingFee()).isEqualByComparingTo("6.00");
        assertThat(order.getTotal()).isEqualByComparingTo("33.25");
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(order.getItems()).hasSize(2);
        assertThat(fixtures.stockOf(mug)).isEqualTo(3);
        assertThat(fixtures.stockOf(pot)).isEqualTo(4);
        verify(gateway).charge(anyString(), eq(new BigDecimal("33.25")), any());
    }

    @Test
    void shippingIsFreeFromTheThreshold() {
        Product lamp = fixtures.product("75.00", 1);
        Order order = service.place(customer.getId(), Map.of(lamp.getId(), 1), form(PaymentMethod.CARD, "75.00"));
        assertThat(order.getShippingFee()).isEqualByComparingTo("0");
    }

    @Test
    void takesNothingWhenOneItemIsShort() {
        Product plenty = fixtures.product("10.00", 5);
        Product scarce = fixtures.product("10.00", 1);

        assertThatThrownBy(() -> service.place(customer.getId(), Map.of(plenty.getId(), 1, scarce.getId(), 2),
                form(PaymentMethod.CARD, "36.00"))).isInstanceOf(OrderException.class);

        assertThat(fixtures.stockOf(plenty)).isEqualTo(5);
        assertThat(fixtures.stockOf(scarce)).isEqualTo(1);
        verify(gateway, never()).charge(any(), any(), any());
    }

    @Test
    void aDeclinedCardLeavesNoTrace() {
        when(gateway.charge(anyString(), any(), any())).thenReturn(PaymentGateway.Result.declined());
        Product mug = fixtures.product("10.00", 5);
        CheckoutForm form = form(PaymentMethod.CARD, "16.00");

        assertThatThrownBy(() -> service.place(customer.getId(), Map.of(mug.getId(), 1), form))
                .isInstanceOf(OrderException.class).hasMessageContaining("declined");

        assertThat(fixtures.stockOf(mug)).isEqualTo(5);
        assertThat(service.findByCheckoutToken(form.checkoutToken(), customer.getId())).isEmpty();
    }

    @Test
    void neverChargesATotalTheCustomerDidNotSee() {
        Product mug = fixtures.product("10.00", 5);
        fixtures.changePrice(mug, "12.00");

        assertThatThrownBy(() -> service.place(customer.getId(), Map.of(mug.getId(), 1), form(PaymentMethod.CARD, "16.00")))
                .isInstanceOf(OrderException.class).hasMessageContaining("Prices changed");

        assertThat(fixtures.stockOf(mug)).isEqualTo(5);
        verify(gateway, never()).charge(any(), any(), any());
    }

    @Test
    void theSameCheckoutCannotBeChargedTwice() {
        Product mug = fixtures.product("10.00", 5);
        CheckoutForm form = form(PaymentMethod.CARD, "16.00");
        service.place(customer.getId(), Map.of(mug.getId(), 1), form);

        assertThatThrownBy(() -> service.place(customer.getId(), Map.of(mug.getId(), 1), form))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(fixtures.stockOf(mug)).isEqualTo(4);
        verify(gateway, times(1)).charge(any(), any(), any());
    }

    @Test
    void concurrentCheckoutsNeverOversell() throws Exception {
        Product rare = fixtures.product("10.00", 3);

        List<Object> results = atOnce(8, () -> service.place(customer.getId(), Map.of(rare.getId(), 1),
                form(PaymentMethod.CASH_ON_DELIVERY, "16.00")));

        assertThat(results).filteredOn(Order.class::isInstance).hasSize(3);
        assertThat(results).filteredOn(OrderException.class::isInstance).hasSize(5);
        assertThat(fixtures.stockOf(rare)).isZero();
    }

    @Test
    void concurrentCancellationsRefundAndRestockOnce() throws Exception {
        Product mug = fixtures.product("10.00", 5);
        Order order = service.place(customer.getId(), Map.of(mug.getId(), 2), form(PaymentMethod.CARD, "26.00"));

        atOnce(4, () -> {
            service.cancelOwn(order.getNumber(), customer.getId());
            return null;
        });

        Order cancelled = orders.findByNumber(order.getNumber()).orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(cancelled.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(fixtures.stockOf(mug)).isEqualTo(5);
        verify(gateway, times(1)).refund(eq("ref-1"), any(), any());
    }

    @Test
    void cashOnDeliveryIsPaidWhenDelivered() {
        Product mug = fixtures.product("10.00", 5);
        Order order = service.place(customer.getId(), Map.of(mug.getId(), 1), form(PaymentMethod.CASH_ON_DELIVERY, "16.00"));
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);

        service.changeStatus(order.getNumber(), OrderStatus.SHIPPED);
        assertThatThrownBy(() -> service.cancelOwn(order.getNumber(), customer.getId())).isInstanceOf(OrderException.class);
        service.changeStatus(order.getNumber(), OrderStatus.DELIVERED);

        assertThat(orders.findByNumber(order.getNumber()).orElseThrow().getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        verify(gateway, never()).charge(any(), any(), any());
    }

    @Test
    void customersCannotCancelEachOthersOrders() {
        Product mug = fixtures.product("10.00", 5);
        Order order = service.place(customer.getId(), Map.of(mug.getId(), 1), form(PaymentMethod.CARD, "16.00"));

        assertThatThrownBy(() -> service.cancelOwn(order.getNumber(), fixtures.customer().getId()))
                .isInstanceOf(OrderNotFoundException.class);
    }

    private static CheckoutForm form(PaymentMethod method, String total) {
        return new CheckoutForm("Test Customer", "+1 555 0100", "1 Test Street", "Testville", "12345", "Testland",
                method, UUID.randomUUID().toString(), new BigDecimal(total));
    }

    /** Runs the task on several threads released together. Collects each result or exception. */
    private static List<Object> atOnce(int threads, Callable<?> task) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return task.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
