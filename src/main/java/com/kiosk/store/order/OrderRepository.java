package com.kiosk.store.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByCheckoutTokenAndUserId(String checkoutToken, Long userId);

    @EntityGraph(attributePaths = {"items", "items.product", "user"})
    Optional<Order> findByNumberAndUserId(String number, Long userId);

    @EntityGraph(attributePaths = {"items", "items.product", "user"})
    Optional<Order> findByNumber(String number);

    Page<Order> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    Page<Order> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    @EntityGraph(attributePaths = "user")
    Page<Order> findByStatusOrderByCreatedAtDescIdDesc(OrderStatus status, Pageable pageable);

    Optional<Order> findFirstBySharedCartIdOrderByIdDesc(Long sharedCartId);

    boolean existsBySharedCartIdAndStatusNot(Long sharedCartId, OrderStatus status);

    @Query("""
            select o.number from Order o
            where o.status = com.kiosk.store.order.OrderStatus.AWAITING_PAYMENT and o.paymentDeadline <= :now
            """)
    List<String> findNumbersPastDeadline(Instant now);

    long countByStatus(OrderStatus status);

    @Query("select coalesce(sum(o.total), 0) from Order o where o.paymentStatus = com.kiosk.store.order.PaymentStatus.PAID")
    BigDecimal paidRevenue();

    /** Locks the row so that two status changes for one order run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.number = :number")
    Optional<Order> lockByNumber(String number);
}
