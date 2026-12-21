package com.expensebot.conversation.eval;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
class ExtractionDatasetTest {

    static final Path DATASET = Path.of("eval/extraction/dataset.jsonl");

    @TempDir
    Path dir;

    private Path file(String... lines) throws IOException {
        return Files.write(dir.resolve("dataset.jsonl"), String.join("\n", lines).getBytes());
    }

    @Test
    void theRepositoryDatasetIsValidAndLargeEnough() throws IOException {
        ExtractionDataset dataset = ExtractionDataset.load(DATASET);

        assertThat(dataset.cases()).hasSizeGreaterThanOrEqualTo(30);
        assertThat(dataset.cases()).extracting(ExtractionCase::kind).contains(ExtractionCase.Kind.values());
        assertThat(dataset.cases()).anyMatch(c -> !c.extraCategories().isEmpty());
        assertThat(dataset.cases()).allMatch(c -> !c.tags().isEmpty());
    }

    @Test
    void readsCasesAndSkipsBlankLines() throws IOException {
        ExtractionDataset dataset = ExtractionDataset.load(file(
                "{\"id\":\"a\",\"message\":\"steam 5000\",\"amount\":\"5000\",\"category\":\"Juegos\","
                        + "\"extraCategories\":[\"Juegos\"],\"tags\":[\"custom-category\"]}",
                "",
                "{\"id\":\"b\",\"message\":\"hola\",\"amount\":null,\"category\":null}",
                "{\"id\":\"c\",\"message\":\"tomé un café\",\"description\":\"café\"}",
                "{\"id\":\"d\",\"message\":\"5000 o 3000\",\"amountCandidates\":[\"5000\",\"3000\"],"
                        + "\"category\":\"Otros\"}"));

        assertThat(dataset.cases()).extracting(ExtractionCase::kind).containsExactly(ExtractionCase.Kind.FOUND,
                ExtractionCase.Kind.NOT_AN_EXPENSE, ExtractionCase.Kind.ASK_AMOUNT, ExtractionCase.Kind.AMBIGUOUS);
        ExtractionCase first = dataset.cases().getFirst();
        assertThat(first.amount()).isEqualByComparingTo(new BigDecimal("5000"));
        assertThat(first.offeredCategories()).endsWith("Juegos").contains("Otros");
        assertThat(dataset.cases().get(1).tags()).isEmpty();
        assertThat(dataset.cases().get(3).amountCandidates()).hasSize(2);
    }

    @Test
    void theVersionChangesWithTheContent() throws IOException {
        String line = "{\"id\":\"a\",\"message\":\"luz 100\",\"amount\":\"100\",\"category\":\"Servicios\"}";
        String first = ExtractionDataset.load(file(line)).version();
        String same = ExtractionDataset.load(file(line)).version();
        String changed = ExtractionDataset.load(file(line.replace("100\",", "200\","))).version();

        assertThat(first).hasSize(8).isEqualTo(same).isNotEqualTo(changed);
    }

    @Test
    void rejectsAMisspelledField() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"luz 100\",\"amount\":\"100\",\"catgory\":\"Servicios\"}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 1");
    }

    @Test
    void rejectsACategoryThatIsNotOffered() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"steam 100\",\"amount\":\"100\",\"category\":\"Juegos\"}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .hasMessageContaining("category must be one of");
    }

    @Test
    void rejectsAnExpenseWithoutCategory() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"gasté 100\",\"amount\":\"100\",\"category\":null}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .hasMessageContaining("category must be one of");
    }

    @Test
    void rejectsACategoryForAMessageThatIsNotAnExpense() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"hola\",\"amount\":null,\"category\":\"Servicios\"}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .hasMessageContaining("not an expense");
    }

    @Test
    void rejectsAnAmountTogetherWithCandidates() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"5000 o 3000\",\"amount\":\"5000\","
                + "\"amountCandidates\":[\"5000\",\"3000\"],\"category\":\"Otros\"}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .hasMessageContaining("exclude each other");
    }

    @Test
    void rejectsFewerThanTwoDistinctCandidates() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"5000 o 5000\","
                + "\"amountCandidates\":[\"5000\",\"5000.00\"],\"category\":\"Otros\"}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .hasMessageContaining("two or more distinct positive amounts");
    }

    @Test
    void readsACorrectionWithItsNewValuesAndReference() throws IOException {
        ExtractionCase correction = ExtractionDataset.load(file("{\"id\":\"a\",\"message\":\"la nafta eran 3500\","
                + "\"correction\":true,\"amount\":\"3500\",\"reference\":\"la nafta\"}")).cases().getFirst();

        assertThat(correction.kind()).isEqualTo(ExtractionCase.Kind.CORRECTION);
        assertThat(correction.category()).isNull();
        assertThat(correction.reference()).isEqualTo("la nafta");
    }

    @Test
    void rejectsCandidatesInACorrection() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"no, 5000 o 3000\",\"correction\":true,"
                + "\"amountCandidates\":[\"5000\",\"3000\"]}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .hasMessageContaining("a correction has no amountCandidates");
    }

    @Test
    void rejectsAReferenceOutsideACorrection() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"luz 100\",\"amount\":\"100\","
                + "\"category\":\"Servicios\",\"reference\":\"luz\"}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .hasMessageContaining("only a correction has a reference");
    }

    @Test
    void rejectsDuplicateIds() throws IOException {
        String line = "{\"id\":\"a\",\"message\":\"luz 100\",\"amount\":\"100\",\"category\":\"Servicios\"}";

        assertThatThrownBy(() -> ExtractionDataset.load(file(line, line)))
                .hasMessageContaining("line 2")
                .hasMessageContaining("duplicate id");
    }

    @Test
    void rejectsAMissingMessage() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"amount\":\"100\",\"category\":\"Servicios\"}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 1");
    }

    @Test
    void readsACaseWithSeveralPurchases() throws IOException {
        ExtractionDataset dataset = ExtractionDataset.load(file(
                "{\"id\":\"a\",\"message\":\"nafta 5000 y fideos\",\"items\":["
                        + "{\"amount\":\"5000\",\"description\":\"nafta\",\"category\":\"Transporte\"},"
                        + "{\"amount\":null,\"description\":\"fideos\"}]}"));

        ExtractionCase several = dataset.cases().getFirst();
        assertThat(several.kind()).isEqualTo(ExtractionCase.Kind.SEVERAL);
        assertThat(several.items()).containsExactly(
                new ExtractionCase.Item(new BigDecimal("5000"), "nafta", "Transporte"),
                new ExtractionCase.Item(null, "fideos", null));
    }

    @Test
    void rejectsItemsWithASinglePurchase() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"nafta 5000\",\"items\":["
                + "{\"amount\":\"5000\",\"description\":\"nafta\",\"category\":\"Transporte\"}]}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("two or more purchases");
    }

    @Test
    void rejectsAPurchaseWithAnAmountAndNoCategory() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"nafta 5000, café 1500\",\"items\":["
                + "{\"amount\":\"5000\",\"description\":\"nafta\",\"category\":\"Transporte\"},"
                + "{\"amount\":\"1500\",\"description\":\"café\"}]}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("item category");
    }

    @Test
    void rejectsItemsTogetherWithAnAmountOfTheirOwn() throws IOException {
        Path dataset = file("{\"id\":\"a\",\"message\":\"nafta 5000, café 1500\",\"amount\":\"6500\","
                + "\"category\":\"Transporte\",\"items\":["
                + "{\"amount\":\"5000\",\"description\":\"nafta\",\"category\":\"Transporte\"},"
                + "{\"amount\":\"1500\",\"description\":\"café\",\"category\":\"Alimentación\"}]}");

        assertThatThrownBy(() -> ExtractionDataset.load(dataset))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no amount, candidates, description or category of its own");
    }
}
