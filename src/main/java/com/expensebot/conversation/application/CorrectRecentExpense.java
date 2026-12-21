package com.expensebot.conversation.application;

import com.expensebot.accounts.Channel;
import com.expensebot.conversation.application.CandidatePicker.Pick;
import com.expensebot.conversation.domain.PendingCorrection;
import com.expensebot.expenses.CategoryView;
import com.expensebot.expenses.EditExpenseCommand;
import com.expensebot.expenses.EditExpenseUseCase;
import com.expensebot.expenses.ExpenseNotFoundException;
import com.expensebot.expenses.ListRecentExpensesUseCase;
import com.expensebot.expenses.RegisteredExpense;
import com.expensebot.expenses.UnknownCategoryException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Applies a correction the user wrote in the chat ("no, eran 15500", "la nafta eran 3500", "categoría ocio") to one of
 * the expenses the user registered recently through the same channel. Only the amount, the description and the
 * category change, through {@link EditExpenseUseCase}.
 * <p>
 * Which expense: without a reference, the one the last message registered; with a reference, the only recent one whose
 * description contains it. Several (the last message registered more than one, or the reference names more than one)
 * or none are never guessed. With several, the bot lists them and keeps a
 * {@link PendingCorrection} so the next message can pick one ({@link #resolvePending}); with none, it says so and
 * changes nothing. Every reply is a fixed text.
 */
@Slf4j
@Service
class CorrectRecentExpense {
    static final String CORRECTED = "✏️ Corregí %s\n%s";
    static final String NO_RECENT = "No encontré un gasto reciente para corregir. "
            + "Los anteriores los podés editar desde el panel web.";
    static final String NOT_EDITABLE = "Solo puedo corregir el monto, la descripción o la categoría.";
    static final String UNKNOWN_CATEGORY = "No tengo la categoría «%s». Las disponibles son: %s.";
    // The options are listed oldest first, like the chat: "la última" is both the last option and the last expense.
    static final String WHICH_ONE = "¿Cuál querés corregir? Respondé con el número o describilo.";
    static final String SEVERAL_MATCH = "🔎 Encontré varios gastos recientes de «%s»:\n%s\n" + WHICH_ONE;
    static final String SEVERAL_IN_MESSAGE = "🔎 Ese mensaje registró %d gastos:\n%s\n" + WHICH_ONE;
    static final String UNCLEAR = "🤔 No me quedó claro cuál.\n%s\n" + WHICH_ONE;
    static final String NONE_MATCH = "No encontré un gasto reciente de «%s». Los recientes son: %s.";
    static final String INVALID = "No pude corregir el gasto: el valor nuevo no es válido.";

    // "la nafta" names the same expense as "nafta YPF": a leading article is not part of the name.
    private static final Pattern LEADING_ARTICLE = Pattern.compile("^(el|la|los|las|lo|un|una|unos|unas)(\\s+|$)");

    private final ListRecentExpensesUseCase listRecentExpenses;
    private final EditExpenseUseCase editExpense;
    private final PendingCorrectionRepository pendingCorrections;
    private final CandidatePicker candidatePicker;
    private final Clock clock;
    private final Duration window;
    private final Duration pendingTtl;

    CorrectRecentExpense(ListRecentExpensesUseCase listRecentExpenses,
                         EditExpenseUseCase editExpense,
                         PendingCorrectionRepository pendingCorrections,
                         CandidatePicker candidatePicker,
                         Clock clock,
                         @Value("${conversation.correction.window:30m}") Duration window,
                         @Value("${conversation.correction.pending-ttl:10m}") Duration pendingTtl) {
        this.listRecentExpenses = listRecentExpenses;
        this.editExpense = editExpense;
        this.pendingCorrections = pendingCorrections;
        this.candidatePicker = candidatePicker;
        this.clock = clock;
        this.window = window;
        this.pendingTtl = pendingTtl;
    }

    /**
     * @param categories the catalog, to turn the category name of the correction into an id
     * @return the text to send back: what was corrected, or why nothing was
     */
    String replyTo(UUID userId, Channel channel, Extraction.Correction correction, List<CategoryView> categories) {
        if (correction.changesNothing()) {
            return NOT_EDITABLE;
        }
        // Unlike a new expense, an unknown category does not fall back to Other: the user asked for a specific one.
        Optional<UUID> categoryId = CategoryMatcher.match(correction.categoryName(), categories);
        if (correction.categoryName() != null && categoryId.isEmpty()) {
            return unknownCategory(correction.categoryName(), categories);
        }

        List<RegisteredExpense> recent = listRecentExpenses.execute(userId, channel, clock.instant().minus(window));
        if (recent.isEmpty()) {
            return NO_RECENT;
        }
        String name = searchableName(correction.reference());
        List<RegisteredExpense> candidates = name == null ? fromTheLastMessage(recent) : named(recent, name);
        if (candidates.size() > 1) {
            return saveAndAsk(userId, channel, correction, categoryId.orElse(null), candidates);
        }
        if (candidates.isEmpty()) {
            return NONE_MATCH.formatted(correction.reference(), list(recent));
        }
        var command = new EditExpenseCommand(userId, candidates.getFirst().id(), correction.amount(),
                correction.description(), categoryId.orElse(null));
        return edit(command, unknownCategory(correction.categoryName(), categories));
    }

    /**
     * Reads the message as the answer to "which one?" when a correction is waiting, and applies the stored values to
     * the expense it picks. A reply that does not single one out repeats the question; a reply about something else
     * drops the correction and is not handled here.
     *
     * @return the reply, or empty when no correction is waiting or the message is about something else: the caller
     * handles it as a regular message
     */
    Optional<String> resolvePending(UUID userId, Channel channel, String text) {
        Optional<PendingCorrection> waiting = pendingCorrections.find(userId, channel)
                .filter(pending -> !pending.isExpiredAt(clock.instant()));
        if (waiting.isEmpty()) {
            return Optional.empty();
        }
        PendingCorrection pending = waiting.get();
        Pick pick = candidatePicker.pick(text, pending.getOptions());
        // a number outside the list is read as not knowing which one: the model misread, the user did not change topic
        Optional<UUID> chosen = pick instanceof Pick.Chosen(int number) ? pending.candidateAt(number) : Optional.empty();
        if (chosen.isPresent()) {
            pendingCorrections.delete(userId, channel);
            var command = new EditExpenseCommand(userId, chosen.get(), pending.getAmount(), pending.getDescription(),
                    pending.getCategoryId());
            // The category was valid when the correction was read; only deleting it meanwhile makes it unknown.
            return Optional.of(edit(command, INVALID));
        }
        if (pick instanceof Pick.Other) {
            pendingCorrections.delete(userId, channel);
            return Optional.empty();
        }
        return Optional.of(UNCLEAR.formatted(pending.getOptions()));
    }

    /** The most recent expense and the others registered from its same message. */
    private static List<RegisteredExpense> fromTheLastMessage(List<RegisteredExpense> recent) {
        RegisteredExpense newest = recent.getFirst();
        UUID messageRef = newest.messageRef();
        if (messageRef == null) {
            // Stored before messages were tracked: nothing says which other expenses came with it.
            return List.of(newest);
        }
        return recent.stream().filter(expense -> messageRef.equals(expense.messageRef())).toList();
    }

    /** Every recent expense whose description contains the name. */
    private static List<RegisteredExpense> named(List<RegisteredExpense> recent, String name) {
        return recent.stream().filter(expense -> describes(expense, name)).toList();
    }

    private static boolean describes(RegisteredExpense expense, String name) {
        return expense.description() != null && CategoryMatcher.normalize(expense.description()).contains(name);
    }

    /** "la Nafta" becomes "nafta"; null when nothing is left to search for (no reference, or only "la"). */
    private static String searchableName(String reference) {
        if (reference == null) {
            return null;
        }
        String name = LEADING_ARTICLE.matcher(CategoryMatcher.normalize(reference)).replaceFirst("");
        return name.isEmpty() ? null : name;
    }

    /**
     * Keeps the correction until the user picks one of the candidates (or it expires) and returns the question.
     *
     * @param candidates newest first, as the expenses module lists them
     */
    private String saveAndAsk(UUID userId, Channel channel, Extraction.Correction correction, UUID categoryId,
                              List<RegisteredExpense> candidates) {
        List<RegisteredExpense> oldestFirst = candidates.reversed();
        String options = numbered(oldestFirst);
        List<UUID> candidateIds = oldestFirst.stream().map(RegisteredExpense::id).toList();
        Instant expiresAt = clock.instant().plus(pendingTtl);
        PendingCorrection pending = PendingCorrection.create(userId, channel, correction.amount(),
                correction.description(), categoryId, candidateIds, options, expiresAt);
        pendingCorrections.save(pending);
        if (searchableName(correction.reference()) == null) {
            return SEVERAL_IN_MESSAGE.formatted(oldestFirst.size(), options);
        }
        return SEVERAL_MATCH.formatted(correction.reference(), options);
    }

    /** "1. yerba amanda · $9.000\n2. yerba playadito · $10.000". */
    private static String numbered(List<RegisteredExpense> expenses) {
        return IntStream.range(0, expenses.size())
                .mapToObj(i -> "%d. %s · %s".formatted(i + 1, name(expenses.get(i)),
                        ExpenseText.money(expenses.get(i).amount())))
                .collect(Collectors.joining("\n"));
    }

    /**
     * Each documented failure of the edit gets its own reply; anything else is the caller's "try again".
     *
     * @param unknownCategoryReply what to say if the new category no longer exists
     */
    private String edit(EditExpenseCommand command, String unknownCategoryReply) {
        try {
            RegisteredExpense corrected = editExpense.execute(command);
            String name = corrected.description() == null ? "el gasto" : corrected.description();
            return CORRECTED.formatted(name, ExpenseText.summary(corrected));
        } catch (ExpenseNotFoundException e) {
            // Deleted from the web panel between listing and editing.
            return NO_RECENT;
        } catch (UnknownCategoryException e) {
            // The category was deleted between listing the catalog and editing.
            return unknownCategoryReply;
        } catch (IllegalArgumentException e) {
            // The expense rules reject the new value (for example a zero amount or too many decimals).
            log.warn("The correction was rejected expenseId={}: {}", command.expenseId(), e.getMessage());
            return INVALID;
        }
    }

    private static String unknownCategory(String name, List<CategoryView> categories) {
        return UNKNOWN_CATEGORY.formatted(name,
                categories.stream().map(CategoryView::name).collect(Collectors.joining(", ")));
    }

    /** "nafta YPF ($5.000), uber ($3.000)". */
    private static String list(List<RegisteredExpense> expenses) {
        return expenses.stream()
                .map(expense -> "%s (%s)".formatted(name(expense), ExpenseText.money(expense.amount())))
                .collect(Collectors.joining(", "));
    }

    /** The description, or the category when there is none. */
    private static String name(RegisteredExpense expense) {
        return expense.description() == null ? expense.categoryName() : expense.description();
    }
}
