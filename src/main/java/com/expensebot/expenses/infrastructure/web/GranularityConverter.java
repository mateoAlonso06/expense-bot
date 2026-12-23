package com.expensebot.expenses.infrastructure.web;

import com.expensebot.expenses.Granularity;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Reads {@code ?granularity=day} as {@link Granularity#DAY}. Spring's own enum conversion only accepts the constant's
 * exact name ({@code DAY}); the API uses lowercase. An unknown value makes the request fail with a 400.
 */
@Component
class GranularityConverter implements Converter<String, Granularity> {

    @Override
    public Granularity convert(String source) {
        String name = source.trim().toUpperCase(Locale.ROOT);
        return Granularity.valueOf(name);
    }
}
