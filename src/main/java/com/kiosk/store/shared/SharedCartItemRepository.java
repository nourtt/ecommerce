package com.kiosk.store.shared;

import com.kiosk.store.order.OrderLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

interface SharedCartItemRepository extends JpaRepository<SharedCartItem, Long> {

    @Query("""
            select i from SharedCartItem i join fetch i.product join fetch i.member m join fetch m.user
            where m.cart.id = :cartId order by i.id
            """)
    List<SharedCartItem> findByCart(Long cartId);

    /** Ids only, so that checkout reads prices after reserving stock and not from here. */
    @Query("""
            select new com.kiosk.store.order.OrderLine(i.member.user.id, i.product.id, i.quantity)
            from SharedCartItem i where i.member.cart.id = :cartId order by i.id
            """)
    List<OrderLine> findOrderLines(Long cartId);

    @Query("select i from SharedCartItem i join fetch i.member m where i.id = :id and m.cart.id = :cartId")
    Optional<SharedCartItem> findInCart(Long id, Long cartId);

    Optional<SharedCartItem> findByMemberIdAndProductId(Long memberId, Long productId);

    @Query("select coalesce(sum(i.quantity), 0) from SharedCartItem i where i.member.cart.id = :cartId and i.product.id = :productId")
    long quantityInCart(Long cartId, Long productId);
}
