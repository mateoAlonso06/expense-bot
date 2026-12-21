package com.expensebot.conversation.eval;

import com.expensebot.conversation.application.EvalCategoryResolver;
import com.expensebot.conversation.application.ExpenseDraft;
import com.expensebot.conversation.application.Extraction;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * What the extractor returned for one case.
 *
 * @param actual           what the extractor reported
 * @param resolvedCategory the category the user would end up with: the model's name resolved the way the app does,
 *                         {@link ExtractionCase#OTHER} when it does not resolve; null only for an unreadable answer
 * @param rawAnswers       the model's text answers for the case, in call order, before the code read them
 */
public record ExtractionOutcome(ExtractionCase expected, Extraction actual, String resolvedCategory,
                                long latencyMillis, List<String> rawAnswers) {

    /** An outcome without the model's text answers. */
    public ExtractionOutcome(ExtractionCase expected, Extraction actual, String resolvedCategory, long latencyMillis) {
        this(expected, actual, resolvedCategory, latencyMillis, List.of());
    }

    public ExtractionOutcome {
        rawAnswers = rawAnswers == null ? List.of() : List.copyOf(rawAnswers);
        Objects.requireNonNull(expected, "Expected case is required");
        Objects.requireNonNull(actual, "Actual extraction is required");
        if ((actual instanceof Extraction.Unreadable) != (resolvedCategory == null)) {
            throw new IllegalArgumentException("Only an unreadable answer has no resolved category");
        }
    }

    /**
     * The amount part of the answer leads to what the bot should do: the same amount, the same candidates (in any
     * order), a question for the amount, or a request to rephrase. For a correction, it changes exactly the fields the
     * case expects: the same amount (or none), a description only if one is expected, and no category unless one is
     * expected (the category value itself is scored by {@link #categoryCorrect()}).
     */
    public boolean amountCorrect() {
        return switch (expected.kind()) {
            case FOUND -> actual instanceof Extraction.Found(var draft)
                    && draft.amount().compareTo(expected.amount()) == 0;
            case AMBIGUOUS -> actual instanceof Extraction.AmbiguousAmount ambiguous
                    && sameAmounts(ambiguous.candidates(), expected.amountCandidates());
            case ASK_AMOUNT -> actual instanceof Extraction.MissingAmount(String description, var category)
                    && description != null;
            case CORRECTION -> actual instanceof Extraction.Correction correction
                    && sameAmount(correction.amount(), expected.amount())
                    && (correction.description() == null) == (expected.description() == null)
                    && (expected.category() != null || correction.categoryName() == null);
            case SEVERAL -> actual instanceof Extraction.SeveralPurchases several
                    && sameAmountsInOrder(several, expectedWithAmount())
                    && several.withoutAmount().size() == expectedWithoutAmount().size();
            case NOT_AN_EXPENSE -> actual instanceof Extraction.Unreadable
                    || actual instanceof Extraction.MissingAmount(String description, var category)
                    && description == null;
        };
    }

    /** Only meaningful when the case expects a category; a wrong kind of answer counts as a wrong category. */
    public boolean categoryCorrect() {
        return expected.category() != null && expected.category().equals(resolvedCategory);
    }

    /** The user would get {@code Other} although the case expects another category. */
    public boolean fellBackToOther() {
        return expected.category() != null && !ExtractionCase.OTHER.equals(expected.category())
                && ExtractionCase.OTHER.equals(resolvedCategory);
    }

    public boolean failed() {
        boolean wrongItemCategory = itemCategory().hits() < itemCategory().total();
        return !amountCorrect() || (expected.category() != null && !categoryCorrect()) || wrongItemCategory;
    }

    /**
     * Each expected purchase read with its amount: the n-th purchase with an amount has the n-th expected amount, and
     * the n-th purchase without one is reported. Zero of zero for a case without items.
     */
    public ExtractionMetrics.Rate itemAmount() {
        List<ExtractionCase.Item> withAmount = expectedWithAmount();
        List<ExtractionCase.Item> withoutAmount = expectedWithoutAmount();
        int hits = 0;
        if (actual instanceof Extraction.SeveralPurchases several) {
            List<ExpenseDraft> read = several.items();
            for (int i = 0; i < withAmount.size() && i < read.size(); i++) {
                if (read.get(i).amount().compareTo(withAmount.get(i).amount()) == 0) {
                    hits++;
                }
            }
            hits += Math.min(withoutAmount.size(), several.withoutAmount().size());
        }
        return new ExtractionMetrics.Rate(hits, withAmount.size() + withoutAmount.size());
    }

    /**
     * Each expected purchase with a category got it, resolved like the app does. Matched by position among the
     * purchases with an amount, the ones that are stored.
     */
    public ExtractionMetrics.Rate itemCategory() {
        List<ExtractionCase.Item> withAmount = expectedWithAmount();
        int hits = 0;
        if (actual instanceof Extraction.SeveralPurchases several) {
            List<ExpenseDraft> read = several.items();
            for (int i = 0; i < withAmount.size() && i < read.size(); i++) {
                String resolved = EvalCategoryResolver.resolve(read.get(i).categoryName(),
                        expected.offeredCategories(), ExtractionCase.OTHER);
                if (withAmount.get(i).category().equals(resolved)) {
                    hits++;
                }
            }
        }
        return new ExtractionMetrics.Rate(hits, withAmount.size());
    }

    private List<ExtractionCase.Item> expectedWithAmount() {
        return expected.items().stream().filter(item -> item.amount() != null).toList();
    }

    private List<ExtractionCase.Item> expectedWithoutAmount() {
        return expected.items().stream().filter(item -> item.amount() == null).toList();
    }

    private static boolean sameAmountsInOrder(Extraction.SeveralPurchases several, List<ExtractionCase.Item> expected) {
        List<BigDecimal> read = several.items().stream().map(ExpenseDraft::amount).toList();
        return read.size() == expected.size()
                && IntStream.range(0, read.size())
                .allMatch(i -> read.get(i).compareTo(expected.get(i).amount()) == 0);
    }

    private static boolean sameAmount(BigDecimal actual, BigDecimal expected) {
        return actual == null ? expected == null : expected != null && actual.compareTo(expected) == 0;
    }

    private static boolean sameAmounts(List<BigDecimal> actual, List<BigDecimal> expected) {
        return actual.size() == expected.size()
                && actual.stream().allMatch(a -> expected.stream().anyMatch(e -> e.compareTo(a) == 0));
    }
}
