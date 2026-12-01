package com.expensebot.expenses.infrastructure.web;

import com.expensebot.expenses.ExpenseCursor;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

/**
 * The cursor as it travels in the URL: {@code spentOn|createdAt|id} in URL-safe Base64. The client only sends it back,
 * so its content can change without breaking it. It is encoded, not encrypted or signed: it only says where to start
 * reading, and the query always filters by the owner in the token.
 */
final class ExpenseCursorText {
    private static final String SEPARATOR = "|";

    private ExpenseCursorText() {
    }

    static String encode(ExpenseCursor cursor) {
        // Instant.toString keeps the microseconds PostgreSQL stores: without them, expenses could be repeated or skipped.
        String text = String.join(SEPARATOR,
                cursor.spentOn().toString(), cursor.createdAt().toString(), cursor.id().toString());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException if the text is not a cursor */
    static ExpenseCursor decode(String cursor) {
        String text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        String[] parts = text.split("\\|", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("A cursor has three parts");
        }
        try {
            LocalDate spentOn = LocalDate.parse(parts[0]);
            Instant createdAt = Instant.parse(parts[1]);
            requireStorableYear(spentOn.getYear());
            requireStorableYear(createdAt.atOffset(ZoneOffset.UTC).getYear());
            return new ExpenseCursor(spentOn, createdAt, UUID.fromString(parts[2]));
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("The cursor has an invalid date", e);
        }
    }

    /** Java parses years PostgreSQL rejects, and a rejected date would be a 500. */
    private static void requireStorableYear(int year) {
        if (year < 1 || year > 9999) {
            throw new IllegalArgumentException("The cursor has a date out of range");
        }
    }
}
