package com.kiosk.store.catalog;

import org.springframework.data.domain.Sort;

public enum SortOption {
    NEWEST("Newest first", Sort.by(Sort.Direction.DESC, "createdAt")),
    PRICE_LOW("Price: low to high", Sort.by("price")),
    PRICE_HIGH("Price: high to low", Sort.by(Sort.Direction.DESC, "price")),
    NAME("Name: A to Z", Sort.by("name"));

    private final String label;
    private final Sort sort;

    SortOption(String label, Sort sort) {
        this.label = label;
        this.sort = sort.and(Sort.by(Sort.Direction.DESC, "id")); // stable order across pages
    }

    public String getLabel() { return label; }
    public Sort toSort() { return sort; }

    /** Unknown values in a hand-edited or outdated URL fall back to the default. */
    public static SortOption parse(String value) {
        for (SortOption option : values()) {
            if (option.name().equalsIgnoreCase(value)) {
                return option;
            }
        }
        return NEWEST;
    }
}
