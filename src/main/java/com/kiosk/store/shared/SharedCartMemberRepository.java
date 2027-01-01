package com.kiosk.store.shared;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

interface SharedCartMemberRepository extends JpaRepository<SharedCartMember, Long> {

    boolean existsByCartIdAndUserId(Long cartId, Long userId);

    Optional<SharedCartMember> findByCartIdAndUserId(Long cartId, Long userId);

    @EntityGraph(attributePaths = "user")
    List<SharedCartMember> findByCartIdOrderById(Long cartId);

    long countByCartId(Long cartId);

    @EntityGraph(attributePaths = {"cart", "cart.owner"})
    List<SharedCartMember> findByUserIdOrderByIdDesc(Long userId, Limit limit);

    /** Carts this person can still add to: those without an order, or whose order was cancelled. */
    @EntityGraph(attributePaths = "cart")
    @Query("""
            select m from SharedCartMember m
            where m.user.id = :userId and not exists (
                select 1 from Order o
                where o.sharedCartId = m.cart.id and o.status <> com.kiosk.store.order.OrderStatus.CANCELLED)
            order by m.id desc
            """)
    List<SharedCartMember> findOpen(Long userId);
}
