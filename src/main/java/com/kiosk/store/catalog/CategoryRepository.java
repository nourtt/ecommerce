package com.kiosk.store.catalog;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findAllByOrderByName();

    boolean existsBySlug(String slug);

    boolean existsByNameIgnoreCase(String name);
}
