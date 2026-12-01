package com.expensebot.expenses.infrastructure.web;

import com.expensebot.expenses.ExpenseCursor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@Tag("unit")
class ExpenseCursorTextTest {

    @Test
    void decodesTheSamePositionItEncodedWithItsMicroseconds() {
        var cursor = new ExpenseCursor(LocalDate.of(2026, 11, 13), Instant.parse("2026-11-13T15:00:00.123456Z"),
                UUID.randomUUID());

        assertThat(ExpenseCursorText.decode(ExpenseCursorText.encode(cursor))).isEqualTo(cursor);
    }

    @Test
    void canTravelInAUrlWithoutEscaping() {
        var cursor = new ExpenseCursor(LocalDate.of(2026, 11, 13), Instant.parse("2026-11-13T15:00:00Z"),
                UUID.randomUUID());

        assertThat(ExpenseCursorText.encode(cursor)).matches("[A-Za-z0-9_-]+");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "2026-11-13|2026-11-13T15:00:00Z",
            "2026-11-13|2026-11-13T15:00:00Z|00000000-0000-0000-0000-000000000001|extra",
            "2026-13-01|2026-11-13T15:00:00Z|00000000-0000-0000-0000-000000000001",
            "2026-11-13|yesterday|00000000-0000-0000-0000-000000000001",
            "2026-11-13|2026-11-13T15:00:00Z|not-a-uuid",
            "+999999999-01-01|2026-11-13T15:00:00Z|00000000-0000-0000-0000-000000000001",
            "-5000-01-01|2026-11-13T15:00:00Z|00000000-0000-0000-0000-000000000001",
            "2026-11-13|+1000000000-01-01T00:00:00Z|00000000-0000-0000-0000-000000000001",
            "2026-11-13|-5000-01-01T00:00:00Z|00000000-0000-0000-0000-000000000001"
    })
    void rejectsATextThatIsNotAPositionTheDatabaseCanCompare(String text) {
        String cursor = Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));

        assertThatIllegalArgumentException().isThrownBy(() -> ExpenseCursorText.decode(cursor));
    }

    @Test
    void rejectsATextThatIsNotBase64() {
        assertThatIllegalArgumentException().isThrownBy(() -> ExpenseCursorText.decode("***"));
    }
}
