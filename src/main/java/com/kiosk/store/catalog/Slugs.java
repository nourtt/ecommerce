package com.kiosk.store.catalog;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

public final class Slugs {
    private Slugs() {
    }

    /** Keeps letters of any script, so a name written in Cyrillic still gets a readable address. */
    public static String unique(String name, Predicate<String> taken) {
        String base = Normalizer.normalize(name, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", "-")
                .replaceAll("^-|-$", "");
        if (base.isEmpty()) {
            base = "item";
        }
        base = base.substring(0, Math.min(base.length(), 90));
        String slug = base;
        for (int n = 2; taken.test(slug); n++) {
            slug = base + "-" + n;
        }
        return slug;
    }
}
