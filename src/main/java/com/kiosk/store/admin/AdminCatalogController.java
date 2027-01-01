package com.kiosk.store.admin;

import com.kiosk.store.catalog.Category;
import com.kiosk.store.catalog.CategoryRepository;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.catalog.Slugs;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;

@Controller
@RequestMapping("/admin")
class AdminCatalogController {
    private static final String CONFLICT =
            "This product changed while you were editing, perhaps because one was sold. Check the current values below and save again.";

    private final ProductRepository products;
    private final CategoryRepository categories;
    private final ImageStorage images;

    AdminCatalogController(ProductRepository products, CategoryRepository categories, ImageStorage images) {
        this.products = products;
        this.categories = categories;
        this.images = images;
    }

    @GetMapping("/products")
    String list(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("products", products.findPage(
                PageRequest.of(Math.clamp(page, 0, 100_000), 25, Sort.by("name", "id"))));
        return "admin/products";
    }

    @GetMapping("/products/new")
    String create(Model model) {
        model.addAttribute("form", ProductForm.empty());
        return form(null, model);
    }

    @GetMapping("/products/{id}")
    String edit(@PathVariable Long id, Model model) {
        Product product = find(id);
        model.addAttribute("form", ProductForm.of(product));
        return form(product, model);
    }

    @PostMapping("/products")
    String create(@Valid @ModelAttribute("form") ProductForm form, BindingResult errors,
                  @RequestParam(required = false) MultipartFile image, Model model, RedirectAttributes redirect)
            throws IOException {
        Category category = category(form, errors);
        String imageUrl = saveImage(image, errors, model);
        if (errors.hasErrors()) {
            return form(null, model);
        }
        Product product = new Product(form.name().strip(), Slugs.unique(form.name(), products::existsBySlug),
                form.description().strip(), form.price(), form.stock(), imageUrl, category);
        product.update(product.getName(), product.getDescription(), form.price(), form.stock(), category, form.active());
        products.save(product);
        redirect.addFlashAttribute("notice", product.getName() + " is added.");
        return "redirect:/admin/products";
    }

    @PostMapping("/products/{id}")
    String update(@PathVariable Long id, @Valid @ModelAttribute("form") ProductForm form, BindingResult errors,
                  @RequestParam(required = false) MultipartFile image, Model model, RedirectAttributes redirect)
            throws IOException {
        Product product = find(id);
        if (product.getVersion() != form.version()) {
            redirect.addFlashAttribute("error", CONFLICT);
            return "redirect:/admin/products/" + id;
        }
        Category category = category(form, errors);
        String imageUrl = saveImage(image, errors, model);
        if (errors.hasErrors()) {
            return form(product, model);
        }
        product.update(form.name().strip(), form.description().strip(), form.price(), form.stock(), category, form.active());
        if (imageUrl != null) {
            product.setImageUrl(imageUrl);
        }
        try {
            products.save(product);
        } catch (ObjectOptimisticLockingFailureException e) {
            redirect.addFlashAttribute("error", CONFLICT);
            return "redirect:/admin/products/" + id;
        }
        redirect.addFlashAttribute("notice", product.getName() + " is saved.");
        return "redirect:/admin/products";
    }

    @GetMapping("/categories")
    String categories(Model model) {
        model.addAttribute("categories", categories.findAllByOrderByName());
        return "admin/categories";
    }

    @PostMapping("/categories")
    String addCategory(@RequestParam String name, RedirectAttributes redirect) {
        String trimmed = name.strip();
        if (trimmed.isEmpty() || trimmed.length() > 80) {
            redirect.addFlashAttribute("error", "Enter a category name of up to 80 characters.");
        } else if (categories.existsByNameIgnoreCase(trimmed)) {
            redirect.addFlashAttribute("error", "There is already a category called " + trimmed + ".");
        } else {
            categories.save(new Category(trimmed, Slugs.unique(trimmed, categories::existsBySlug)));
            redirect.addFlashAttribute("notice", trimmed + " is added.");
        }
        return "redirect:/admin/categories";
    }

    private Product find(Long id) {
        return products.findWithCategory(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Category category(ProductForm form, BindingResult errors) {
        if (form.categoryId() == null) {
            return null; // already reported by validation
        }
        return categories.findById(form.categoryId()).orElseGet(() -> {
            errors.rejectValue("categoryId", "unknown", "Choose a category");
            return null;
        });
    }

    /** Stores the upload only when the rest of the form is valid, so failed saves leave no files behind. */
    private String saveImage(MultipartFile image, BindingResult errors, Model model) throws IOException {
        if (errors.hasErrors() || image == null || image.isEmpty()) {
            return null;
        }
        try {
            return images.save(image);
        } catch (ImageStorage.InvalidImageException e) {
            errors.reject("image", e.getMessage());
            model.addAttribute("imageError", e.getMessage());
            return null;
        }
    }

    private String form(Product product, Model model) {
        model.addAttribute("product", product);
        model.addAttribute("categories", categories.findAllByOrderByName());
        return "admin/product-form";
    }
}
