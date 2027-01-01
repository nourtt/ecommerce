package com.kiosk.store.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /** An empty category slug means "all categories". The pattern uses '!' as its escape character. */
    @EntityGraph(attributePaths = "category")
    @Query("""
            select p from Product p
            where p.active = true
              and (:category = '' or p.category.slug = :category)
              and (lower(p.name) like :pattern escape '!' or lower(p.description) like :pattern escape '!')
            """)
    Page<Product> search(String category, String pattern, Pageable pageable);

    @EntityGraph(attributePaths = "category")
    Optional<Product> findBySlugAndActiveTrue(String slug);

    @EntityGraph(attributePaths = "category")
    List<Product> findTop8ByActiveTrueOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = "category")
    List<Product> findTop4ByActiveTrueAndCategoryIdAndIdNotOrderByCreatedAtDescIdDesc(Long categoryId, Long id);

    @EntityGraph(attributePaths = "category")
    List<Product> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = "category")
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findWithCategory(Long id);

    @EntityGraph(attributePaths = "category")
    @Query("select p from Product p")
    Page<Product> findPage(Pageable pageable);

    List<Product> findTop10ByActiveTrueAndStockLessThanEqualOrderByStockAscNameAsc(int threshold);

    boolean existsBySlug(String slug);

    /**
     * Takes units out of stock only if enough are left, in one statement, so concurrent checkouts
     * cannot oversell. Bumping the version makes a stale admin edit fail instead of undoing the sale.
     *
     * @return 1 if the stock was reserved, 0 if there was not enough
     */
    @Modifying
    @Query("""
            update Product p set p.stock = p.stock - :quantity, p.version = p.version + 1
            where p.id = :id and p.active = true and p.stock >= :quantity
            """)
    int reserve(Long id, int quantity);

    @Modifying
    @Query("update Product p set p.stock = p.stock + :quantity, p.version = p.version + 1 where p.id = :id")
    void restock(Long id, int quantity);
}
