package com.kiosk.store.config;

import com.kiosk.store.account.AccountService;
import com.kiosk.store.account.Role;
import com.kiosk.store.catalog.Category;
import com.kiosk.store.catalog.CategoryRepository;
import com.kiosk.store.catalog.Product;
import com.kiosk.store.catalog.ProductRepository;
import com.kiosk.store.catalog.Slugs;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/** Fills an empty demo database with sample products and a customer account. */
@Component
@Profile("demo")
class DemoData implements ApplicationRunner {
    private final StoreProperties store;
    private final AccountService accounts;
    private final CategoryRepository categories;
    private final ProductRepository products;

    DemoData(StoreProperties store, AccountService accounts, CategoryRepository categories,
             ProductRepository products) {
        this.store = store;
        this.accounts = accounts;
        this.categories = categories;
        this.products = products;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        StoreProperties.Credentials customer = store.demoCustomer();
        if (customer != null && customer.isComplete() && !accounts.exists(customer.email())) {
            accounts.register("Demo Customer", customer.email(), customer.password(), Role.CUSTOMER);
        }
        if (categories.count() > 0) {
            return;
        }

        Category outdoors = category("Outdoors");
        add(outdoors, "Trail Water Bottle", "24.00", 40, "bottle",
                "Double-walled steel, 750 ml. Keeps water cold through a full day out and fits a standard cup holder.");
        add(outdoors, "Canvas Daypack", "68.00", 14, "backpack",
                "Waxed canvas with one roomy compartment, a laptop sleeve and two front pockets. Holds 18 litres.");
        add(outdoors, "Camp Lantern", "39.50", 3, "lantern",
                "Rechargeable lantern with a warm, dimmable light. Runs for 30 hours on low and hangs from its own handle.");

        Category home = category("Home");
        add(home, "Quiet Wall Clock", "45.00", 18, "clock",
                "A 30 cm clock with a sweeping movement, so there is no ticking. Takes one AA battery.");
        add(home, "Terracotta Planter", "19.00", 32, "planter",
                "Unglazed clay pot, 16 cm across, with a drainage hole and matching saucer. Plant not included.");
        add(home, "Beeswax Candle", "16.50", 0, "candle",
                "Hand-poured beeswax in a refillable glass. Burns for about 40 hours with a light honey scent.");

        Category desk = category("Desk");
        add(desk, "Dot Grid Notebook", "14.00", 60, "notebook",
                "A5, 160 pages of 100 gsm paper that takes fountain pen ink. Opens flat on the desk.");
        add(desk, "Task Lamp", "89.00", 9, "lamp",
                "Adjustable arm, weighted base and three brightness levels. The bulb is included and replaceable.");
        add(desk, "Drawing Pencils", "12.00", 45, "pencils",
                "Six cedar pencils from 2H to 4B in a card sleeve. Pre-sharpened.");

        Category kitchen = category("Kitchen");
        add(kitchen, "Stovetop Kettle", "54.00", 11, "kettle",
                "Enamelled steel, 1.6 litres, with a whistle you can lift out of the way. Works on gas and induction.");
        add(kitchen, "Oak Chopping Board", "36.00", 22, "board",
                "Solid oak with a juice groove on one side. 38 by 26 cm, finished with food-safe oil.");
        add(kitchen, "Enamel Mug", "11.00", 75, "mug",
                "A light 350 ml mug that shrugs off drops. Dishwasher safe; keep it out of the microwave.");
    }

    private Category category(String name) {
        return categories.save(new Category(name, Slugs.unique(name, categories::existsBySlug)));
    }

    private void add(Category category, String name, String price, int stock, String image, String description) {
        products.save(new Product(name, Slugs.unique(name, products::existsBySlug), description,
                new BigDecimal(price), stock, "/img/products/" + image + ".svg", category));
    }
}
