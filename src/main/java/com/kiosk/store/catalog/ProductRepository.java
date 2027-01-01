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

    @EntityGraph(attributePaths = "category")
    Page<Product> findByActiveTrue(Pageable pageable);

    @EntityGraph(attributePaths = "category")
    Page<Product> findByActiveTrueAndCategoryId(Long categoryId, Pageable pageable);

    /**
     * How many products have a name or description matching a lower-case LIKE pattern that uses '!' as
     * its escape character. A null category id means all categories. The two queries below take the
     * same arguments and return the same products as each other; they differ only in speed.
     */
    @Query("""
            select count(p) from Product p
            where p.active = true
              and (:categoryId is null or p.category.id = :categoryId)
              and (lower(p.name) like :pattern escape '!' or lower(p.description) like :pattern escape '!')
            """)
    long countMatches(String pattern, Long categoryId);

    /**
     * For few matches: collects them all, then sorts. "Materialized" stops PostgreSQL from merging the
     * two steps and walking the whole catalog in sort order to find a handful of products. The sort
     * columns come from the matches for the same reason.
     */
    @Query("""
            with matches as materialized (
                select m.id as id, m.name as name, m.price as price, m.createdAt as createdAt
                from Product m
                where m.active = true
                  and (:categoryId is null or m.category.id = :categoryId)
                  and (lower(m.name) like :pattern escape '!' or lower(m.description) like :pattern escape '!')
            )
            select p from matches h join Product p on p.id = h.id join fetch p.category
            """)
    List<Product> findRareMatches(String pattern, Long categoryId, Pageable pageable);

    /** For many matches: lets PostgreSQL walk the catalog in sort order and stop once the page is full. */
    @EntityGraph(attributePaths = "category")
    @Query("""
            select p from Product p
            where p.active = true
              and (:categoryId is null or p.category.id = :categoryId)
              and (lower(p.name) like :pattern escape '!' or lower(p.description) like :pattern escape '!')
            """)
    List<Product> findCommonMatches(String pattern, Long categoryId, Pageable pageable);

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
