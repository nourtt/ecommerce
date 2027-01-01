package com.kiosk.store.catalog;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "products")
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String slug;
    private String description;
    private BigDecimal price;
    private int stock;
    private String imageUrl;
    private boolean active = true;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Category category;
    private Instant createdAt = Instant.now();
    @Version
    private long version;

    protected Product() {
    }

    public Product(String name, String slug, String description, BigDecimal price, int stock,
                   String imageUrl, Category category) {
        this.slug = slug;
        this.imageUrl = imageUrl;
        update(name, description, price, stock, category, true);
    }

    /** The slug stays fixed after creation so that existing links keep working. */
    public void update(String name, String description, BigDecimal price, int stock,
                       Category category, boolean active) {
        this.name = name;
        this.description = description;
        this.price = price;
        this.stock = stock;
        this.category = category;
        this.active = active;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public String getDescription() { return description; }
    public BigDecimal getPrice() { return price; }
    public int getStock() { return stock; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public boolean isActive() { return active; }
    public Category getCategory() { return category; }
    public Instant getCreatedAt() { return createdAt; }
    public long getVersion() { return version; }
    public boolean isInStock() { return stock > 0; }
}
