package com.kiosk.store.shared;

import com.kiosk.store.order.OrderChanged;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Tells open pages that a cart changed, using server-sent events. The message carries no data: each
 * page then fetches the cart again with its own sign-in, so nothing can leak through this channel.
 *
 * <p>Listeners are kept in memory, so this only reaches pages connected to the same server.
 */
@Component
class SharedCartUpdates {
    private static final Duration TIMEOUT = Duration.ofMinutes(30); // browsers reconnect by themselves

    private final Map<Long, Set<SseEmitter>> listeners = new ConcurrentHashMap<>();
    /** Sending can block on a slow connection, so it never happens on the thread that made the change. */
    private final ExecutorService sender = Executors.newVirtualThreadPerTaskExecutor();

    SseEmitter subscribe(Long cartId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT.toMillis());
        listeners.compute(cartId, (id, current) -> {
            Set<SseEmitter> set = current == null ? ConcurrentHashMap.newKeySet() : current;
            set.add(emitter);
            return set;
        });
        emitter.onCompletion(() -> forget(cartId, emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> forget(cartId, emitter));
        send(cartId, emitter, () -> SseEmitter.event().comment("connected"));
        return emitter;
    }

    @TransactionalEventListener
    void on(SharedCartChanged event) {
        notifyPages(event.cartId());
    }

    @TransactionalEventListener
    void on(OrderChanged event) {
        notifyPages(event.sharedCartId());
    }

    private void notifyPages(Long cartId) {
        listeners.getOrDefault(cartId, Set.of()).forEach(emitter ->
                sender.execute(() -> send(cartId, emitter, () -> SseEmitter.event().name("changed").data("1"))));
    }

    /** Keeps proxies from closing quiet connections, and finds the ones that are gone. */
    @Scheduled(fixedDelayString = "PT25S")
    void heartbeat() {
        listeners.forEach((cartId, emitters) -> emitters.forEach(emitter ->
                sender.execute(() -> send(cartId, emitter, () -> SseEmitter.event().comment("")))));
    }

    /** Open connections would otherwise hold up a graceful shutdown. */
    @EventListener(ContextClosedEvent.class)
    void close() {
        listeners.values().forEach(emitters -> emitters.forEach(SseEmitter::complete));
        sender.shutdown();
    }

    private void send(Long cartId, SseEmitter emitter, Supplier<SseEmitter.SseEventBuilder> event) {
        try {
            emitter.send(event.get());
        } catch (IOException | IllegalStateException e) {
            forget(cartId, emitter); // the page was closed
        }
    }

    private void forget(Long cartId, SseEmitter emitter) {
        listeners.computeIfPresent(cartId, (id, set) -> {
            set.remove(emitter);
            return set.isEmpty() ? null : set;
        });
    }
}
