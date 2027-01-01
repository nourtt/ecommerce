package com.kiosk.store.order;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PaymentShareRepository extends JpaRepository<PaymentShare, Long> {

    @EntityGraph(attributePaths = {"user", "paidBy"})
    List<PaymentShare> findByOrderIdOrderById(Long orderId);

    /** Loads only the number, so the order can be locked before anything about it is read. */
    @Query("select s.order.number from PaymentShare s where s.id = :shareId and s.order.sharedCartId = :sharedCartId")
    Optional<String> findOrderNumber(Long shareId, Long sharedCartId);
}
