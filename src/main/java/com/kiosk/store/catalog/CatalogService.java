package com.kiosk.store.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class CatalogService {
    static final int PAGE_SIZE = 12;
    private static final int MAX_PAGE = 100_000;

    private final ProductRepository products;
    private final CategoryRepository categories;

    public CatalogService(ProductRepository products, CategoryRepository categories) {
        this.products = products;
        this.categories = categories;
    }

    public Page<Product> search(String query, String category, SortOption sort, int page) {
        String escaped = query.strip().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        int safePage = Math.clamp(page, 0, MAX_PAGE);
        return products.search(category, "%" + escaped + "%",
                PageRequest.of(safePage, PAGE_SIZE, sort.toSort()));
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
