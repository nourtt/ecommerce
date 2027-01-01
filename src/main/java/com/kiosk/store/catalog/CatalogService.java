package com.kiosk.store.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class CatalogService {
    static final int PAGE_SIZE = 12;
    private static final int MAX_PAGE = 100_000;
    /** Estimated from timings with 100,000 products: around here both search strategies cost about the same. */
    static final int COMMON_MATCHES = 1_000;

    private final ProductRepository products;
    private final CategoryRepository categories;

    public CatalogService(ProductRepository products, CategoryRepository categories) {
        this.products = products;
        this.categories = categories;
    }

    /** An empty query or category slug means "any". */
    public Page<Product> search(String query, String category, SortOption sort, int page) {
        Pageable pageable = PageRequest.of(Math.clamp(page, 0, MAX_PAGE), PAGE_SIZE, sort.toSort());

        Long categoryId = null;
        if (!category.isEmpty()) {
            categoryId = categories.findBySlug(category).map(Category::getId).orElse(null);
            if (categoryId == null) {
                return Page.empty(pageable);
            }
        }

        String text = query.strip().toLowerCase(Locale.ROOT);
        if (!text.isEmpty()) {
            String escaped = text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
            return findMatches("%" + escaped + "%", categoryId, pageable);
        }
        return categoryId == null
                ? products.findByActiveTrue(pageable)
                : products.findByActiveTrueAndCategoryId(categoryId, pageable);
    }

    private Page<Product> findMatches(String pattern, Long categoryId, Pageable pageable) {
        long total = products.countMatches(pattern, categoryId);
        if (total == 0) {
            return Page.empty(pageable);
        }
        List<Product> page = total > COMMON_MATCHES
                ? products.findCommonMatches(pattern, categoryId, pageable)
                : products.findRareMatches(pattern, categoryId, pageable);
        return new PageImpl<>(page, pageable, total);
    }

    public Optional<Product> findBySlug(String slug) {
        return products.findBySlugAndActiveTrue(slug);
    }

    public List<Product> newest() {
        return products.findTop8ByActiveTrueOrderByCreatedAtDescIdDesc();
    }

    public List<Product> related(Product product) {
        return products.findTop4ByActiveTrueAndCategoryIdAndIdNotOrderByCreatedAtDescIdDesc(
                product.getCategory().getId(), product.getId());
    }

    public List<Category> categories() {
        return categories.findAllByOrderByName();
    }
}
