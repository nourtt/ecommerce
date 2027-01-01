package com.kiosk.store.shared;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

interface SharedCartRepository extends JpaRepository<SharedCart, Long> {

    @EntityGraph(attributePaths = "owner")
    Optional<SharedCart> findByJoinToken(String joinToken);

    @EntityGraph(attributePaths = "owner")
    @Query("select c from SharedCart c where c.id = :id")
    Optional<SharedCart> findWithOwner(Long id);

    /** Every change to a cart takes this lock first, so edits and checkout take turns. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from SharedCart c where c.id = :id")
    Optional<SharedCart> lock(Long id);
}
