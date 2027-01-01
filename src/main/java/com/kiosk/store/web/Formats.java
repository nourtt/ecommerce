package com.kiosk.store.web;

import com.kiosk.store.config.StoreProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

/** Formatting helpers for templates, used as {@code @formats.money(...)}. */
@Component("formats")
public class Formats {
    private final StoreProperties store;
    private final DateTimeFormatter dateTime;
    private final DateTimeFormatter time;

    public Formats(StoreProperties store) {
        this.store = store;
        this.dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(store.locale()).withZone(ZoneId.systemDefault());
        this.time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                .withLocale(store.locale()).withZone(ZoneId.systemDefault());
    }

    public String money(BigDecimal amount) {
        NumberFormat format = NumberFormat.getCurrencyInstance(store.locale());
        format.setCurrency(store.currency());
        return format.format(amount);
    }

    public String date(Instant instant) {
        return dateTime.format(instant);
    }

    public String time(Instant instant) {
        return time.format(instant);
    }
}
