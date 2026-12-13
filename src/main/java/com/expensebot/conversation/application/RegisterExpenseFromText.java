package com.expensebot.conversation.application;

import com.expensebot.conversation.IncomingMessage;
import com.expensebot.conversation.domain.PendingClarification;
import com.expensebot.expenses.CategoryView;
import com.expensebot.expenses.ListCategoriesUseCase;
import com.expensebot.expenses.RegisterExpenseCommand;
import com.expensebot.expenses.RegisterExpenseUseCase;
import com.expensebot.expenses.RegisteredExpense;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Registers the expense a linked user wrote as free text: the {@link ExpenseExtractor} reads it, the category name is
 * matched against the catalog, and {@link RegisterExpenseUseCase} stores it. When the amount is missing or ambiguous
 * nothing is stored: the bot asks for it and keeps a {@link PendingClarification} until the user answers, writes a new
 * expense, or the question expires.
 * <p>
 * The model only reads the message; this class decides what to do, and every reply is a fixed text. It never throws for
 * a bad message or a provider failure, because the message is already registered as received and the platform will not
 * redeliver it.
 * <p>
 * Deliberately not transactional: the extractor is a slow network call and must not hold a database connection.
 * Storing is one short transaction inside the expenses module.
 */
@Slf4j
@Service
class RegisterExpenseFromText {
    static final String ONLY_TEXT = "Por ahora solo entiendo mensajes de texto. "
            + "Escribime el gasto, por ejemplo: \"$15.000 carnicería\".";
    static final String REPHRASE = "No pude entender el gasto. "
            + "Escribilo con el monto, por ejemplo: \"$15.000 carnicería\".";
    static final String TRY_AGAIN = "Tuve un problema para procesar tu mensaje. Probá de nuevo en un rato.";
    static final String ASK_AMOUNT = "¿Cuánto gastaste en %s?";
    static final String ASK_WHICH_AMOUNT = "¿Fueron %s?";
    static final String ASK_AGAIN = "No entendí el monto. ";
    // A correction is not applied while a question waits; saying so keeps the user from thinking it was not read.
    static final String ANSWER_BEFORE_CORRECTING = "Antes de corregir, respondé esta pregunta y después mandame "
            + "la corrección de nuevo. ";
    // Names what was stored, like the correction reply: an answer to a question ("2000") must read as that expense.
    static final String REGISTERED = "✅ Registré %s\n%s";
    static final String REGISTERED_WITHOUT_DESCRIPTION = "✅ Registré el gasto\n%s";
    static final String OVER_QUOTA = "Llegaste al límite de %d mensajes por hoy. Se renueva a las 00:00.";

    private final ListCategoriesUseCase listCategories;
    private final RegisterExpenseUseCase registerExpense;
    private final ExpenseExtractor expenseExtractor;
    private final PendingClarificationRepository pendingClarifications;
    private final CorrectRecentExpense correctRecentExpense;
    private final LlmUsageQuota llmUsageQuota;
    private final Clock clock;
    private final Duration clarificationTtl;

    RegisterExpenseFromText(ListCategoriesUseCase listCategories,
                            RegisterExpenseUseCase registerExpense,
                            ExpenseExtractor expenseExtractor,
                            PendingClarificationRepository pendingClarifications,
                            CorrectRecentExpense correctRecentExpense,
                            LlmUsageQuota llmUsageQuota,
                            Clock clock,
                            @Value("${conversation.clarification.ttl:10m}") Duration clarificationTtl) {
        this.listCategories = listCategories;
        this.registerExpense = registerExpense;
        this.expenseExtractor = expenseExtractor;
        this.pendingClarifications = pendingClarifications;
        this.correctRecentExpense = correctRecentExpense;
        this.llmUsageQuota = llmUsageQuota;
        this.clock = clock;
        this.clarificationTtl = clarificationTtl;
    }

    /**
     * @return the text to send back: a summary of the stored expense, a question, or why nothing was stored
     */
    String replyTo(UUID userId, IncomingMessage message) {
        String text = message.text();
        if (text == null || text.isBlank()) {
            return ONLY_TEXT; // photos and voice notes come later
        }
        // Checked before anything else: a message over the quota does no other work and never reaches the LLM.
        if (!llmUsageQuota.tryConsume(userId)) {
            log.info("LLM quota reached channel={} eventId={}", message.channel(), message.eventId());
            return OVER_QUOTA.formatted(llmUsageQuota.dailyLimit());
        }

        // "Which expense did you mean?" goes first: its answer ("el segundo", "playadito") would otherwise read as a
        // new expense. Only a correction or a question about an amount can be waiting, never both.
        Optional<String> correctionReply;
        try {
            correctionReply = correctRecentExpense.resolvePending(userId, message.channel(), text);
        } catch (RuntimeException e) {
            // Typically the provider failing while reading the pick. The pending correction stays as it was.
            log.error("Resolving the pending correction failed channel={} eventId={}",
                    message.channel(), message.eventId(), e);
            return TRY_AGAIN;
        }
        if (correctionReply.isPresent()) {
            return correctionReply.get();
        }

        Instant now = clock.instant();
        // An expired question is ignored: the message is read as if the bot had never asked.
        Optional<PendingClarification> pending = pendingClarifications.find(userId, message.channel())
                .filter(p -> !p.isExpiredAt(now));

        List<CategoryView> categories = listCategories.execute();
        Extraction extraction;
        try {
            extraction = expenseExtractor.extract(text, categories.stream().map(CategoryView::name).toList());
        } catch (RuntimeException e) {
            // The provider failed (key, network, rate limit). A pending question stays as it was.
            log.error("The expense extractor failed channel={} eventId={}", message.channel(), message.eventId(), e);
            return TRY_AGAIN;
        }

        if (pending.isPresent()) {
            return answerTo(pending.get(), extraction, userId, message, categories, now);
        }
        return newMessage(extraction, userId, message, categories, now);
    }

    /**
     * No question is waiting: store the expense, or ask for its amount.
     */
    private String newMessage(Extraction extraction, UUID userId, IncomingMessage message,
                              List<CategoryView> categories, Instant now) {
        Instant questionExpiresAt = now.plus(clarificationTtl);
        return switch (extraction) {
            case Extraction.Found(ExpenseDraft draft) ->
                    store(userId, message, draft, message.text(), categories).orElse(REPHRASE);
            case Extraction.MissingAmount missing when missing.describesAPurchase() -> {
                PendingClarification question = PendingClarification.missingAmount(userId, message.channel(),
                        message.text(), missing.description(), missing.categoryName(), questionExpiresAt);
                yield saveAndAsk(question);
            }
            case Extraction.AmbiguousAmount ambiguous -> {
                PendingClarification question = PendingClarification.ambiguousAmount(userId, message.channel(),
                        message.text(), ambiguous.description(), ambiguous.categoryName(), ambiguous.candidates(),
                        questionExpiresAt);
                yield saveAndAsk(question);
            }
            case Extraction.Correction correction ->
                    correctRecentExpense.replyTo(userId, message.channel(), correction, categories);
            // nothing to ask about: neither an amount nor what was bought
            case Extraction.MissingAmount missing -> REPHRASE;
            case Extraction.Unreadable unreadable -> REPHRASE;
        };
    }

    /**
     * A question is waiting. A message that describes something bought is a new expense and the question is
     * abandoned; a message that only gives an amount answers it; anything else repeats the question. A correction is
     * not applied (it could be meant for the expense still waiting, which is not stored yet): the reply says the
     * question comes first.
     */
    private String answerTo(PendingClarification question, Extraction extraction, UUID userId,
                            IncomingMessage message, List<CategoryView> categories, Instant now) {
        return switch (extraction) {
            // A new expense that is stored: nothing replaces the old question, so it is dropped here.
            case Extraction.Found found when found.describesAPurchase() -> {
                pendingClarifications.delete(userId, message.channel());
                yield newMessage(extraction, userId, message, categories, now);
            }
            // A new expense that needs its own question: saving that question replaces the old one.
            case Extraction.MissingAmount missing when missing.describesAPurchase() ->
                    newMessage(extraction, userId, message, categories, now);
            case Extraction.AmbiguousAmount ambiguous when ambiguous.describesAPurchase() ->
                    newMessage(extraction, userId, message, categories, now);
            // "15000": the answer.
            case Extraction.Found(ExpenseDraft answer) ->
                    complete(question, answer.amount(), userId, message, categories);
            // "eran 15000" reads as a correction on its own, but the bot is waiting for an amount: it is the answer.
            case Extraction.Correction correction when correction.onlyChangesTheAmount() ->
                    complete(question, correction.amount(), userId, message, categories);
            case Extraction.Correction correction -> ANSWER_BEFORE_CORRECTING + questionText(question);
            // neither a new expense nor an amount: "hola", "no sé", "5000 o 3000"
            case Extraction.MissingAmount missing -> ASK_AGAIN + questionText(question);
            case Extraction.AmbiguousAmount ambiguous -> ASK_AGAIN + questionText(question);
            case Extraction.Unreadable unreadable -> ASK_AGAIN + questionText(question);
        };
    }

    /**
     * Stores the waiting expense with the amount of the answer; what was bought, the category and the original
     * message come from the question. The question is removed only once the expense is stored.
     * <p>
     * An ambiguous question's candidates do not limit the answer: an amount the user typed outside them is what was
     * really spent ("¿Fueron $5.000 o $3.000?" -> "7000" stores 7000).
     */
    private String complete(PendingClarification question, BigDecimal amount, UUID userId, IncomingMessage message,
                            List<CategoryView> categories) {
        var completed = new ExpenseDraft(amount, question.getDescription(), question.getCategoryName());
        Optional<String> summary = store(userId, message, completed, question.getOriginalMessage(), categories);
        if (summary.isEmpty()) {
            // the expense rules reject the amount (for example 0)
            return ASK_AGAIN + questionText(question);
        }
        pendingClarifications.delete(userId, message.channel());
        return summary.get();
    }

    /**
     * Remembers the question until the user answers (or it expires) and returns its text.
     */
    private String saveAndAsk(PendingClarification question) {
        pendingClarifications.save(question);
        return questionText(question);
    }

    /**
     * "¿Cuánto gastaste en café?" or "¿Fueron $5.000 o $3.000?".
     */
    private static String questionText(PendingClarification clarification) {
        if (!clarification.isAmbiguous()) {
            return ASK_AMOUNT.formatted(clarification.getDescription());
        }
        List<String> amounts = clarification.getAmountCandidates().stream().map(ExpenseText::money)
                .toList();
        String options = String.join(", ", amounts.subList(0, amounts.size() - 1)) + " o " + amounts.getLast();
        return ASK_WHICH_AMOUNT.formatted(options);
    }

    /**
     * @return the summary for the user, or empty when the expense rules reject what was read
     */
    private Optional<String> store(UUID userId, IncomingMessage message, ExpenseDraft draft, String originalMessage,
                                   List<CategoryView> categories) {
        UUID categoryId = CategoryMatcher.match(draft.categoryName(), categories).orElse(null);
        try {
            // One ref per incoming message: a correction without a reference uses it to find what this message stored.
            RegisteredExpense stored = registerExpense.execute(List.of(new RegisterExpenseCommand(userId,
                    draft.amount(), draft.description(), categoryId, null, message.channel(), originalMessage,
                    UUID.randomUUID()))).getFirst();
            return Optional.of(registeredText(stored));
        } catch (IllegalArgumentException e) {
            // The model read something the expense rules reject (for example a zero amount or too many decimals).
            // The use case also throws this for an unknown category, which only happens if the category was deleted
            // between listing and storing.
            log.warn("The extracted expense was rejected channel={} eventId={}: {}",
                    message.channel(), message.eventId(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * "Registré torta de coco: $2.000,00 en Otros (09/12/2026)."
     */
    private static String registeredText(RegisteredExpense stored) {
        if (stored.description() == null) {
            return REGISTERED_WITHOUT_DESCRIPTION.formatted(ExpenseText.summary(stored));
        }
        return REGISTERED.formatted(stored.description(), ExpenseText.summary(stored));
    }

}
