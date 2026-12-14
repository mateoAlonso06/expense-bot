package com.expensebot.conversation.application;

import com.expensebot.accounts.Channel;
import com.expensebot.conversation.Attachment;
import com.expensebot.conversation.AttachmentType;
import com.expensebot.conversation.IncomingMessage;
import com.expensebot.conversation.domain.PendingClarification;
import com.expensebot.expenses.CategoryView;
import com.expensebot.expenses.ListCategoriesUseCase;
import com.expensebot.expenses.RegisterExpenseCommand;
import com.expensebot.expenses.RegisterExpenseUseCase;
import com.expensebot.expenses.RegisteredExpense;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("mocks")
class RegisterExpenseFromTextTest {
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID FOOD_ID = UUID.randomUUID();
    private static final List<CategoryView> CATALOG = List.of(
            new CategoryView(FOOD_ID, "Alimentación"),
            new CategoryView(UUID.randomUUID(), "Otros"));
    private static final Instant NOW = Instant.parse("2026-11-19T12:00:00Z");
    private static final Duration TTL = Duration.ofMinutes(10);

    @Mock
    private ListCategoriesUseCase listCategories;
    @Mock
    private RegisterExpenseUseCase registerExpense;
    @Mock
    private ExpenseExtractor expenseExtractor;
    @Mock
    private PendingClarificationRepository pendingClarifications;
    @Mock
    private CorrectRecentExpense correctRecentExpense;
    @Mock
    private LlmUsageQuota llmUsageQuota;

    private RegisterExpenseFromText registerExpenseFromText;

    @BeforeEach
    void createTheService() {
        // Every test runs under the quota unless it says otherwise; lenient because some tests stop before the check.
        lenient().when(llmUsageQuota.tryConsume(USER_ID)).thenReturn(true);
        registerExpenseFromText = new RegisterExpenseFromText(listCategories, registerExpense, expenseExtractor,
                pendingClarifications, correctRecentExpense, llmUsageQuota, Clock.fixed(NOW, ZoneOffset.UTC), TTL);
    }

    private static IncomingMessage telegram(String text) {
        return new IncomingMessage(Channel.TELEGRAM, "42", "100", text, null);
    }

    private void extractorReads(Extraction extraction) {
        when(listCategories.execute()).thenReturn(CATALOG);
        when(expenseExtractor.extract(any(), any())).thenReturn(extraction);
    }

    /** The stored expense echoes the description it was given, as the real use case does. */
    private void storingAnswers(String amount, String categoryName) {
        when(registerExpense.execute(any())).thenAnswer(invocation -> {
            List<RegisterExpenseCommand> commands = invocation.getArgument(0);
            RegisterExpenseCommand command = commands.getFirst();
            return List.of(new RegisteredExpense(UUID.randomUUID(), new BigDecimal(amount), "ARS",
                    command.description(), categoryName, LocalDate.of(2026, 11, 19), command.messageRef()));
        });
    }

    /** Each command comes back stored, in order, as the real use case does. */
    private void storingEach() {
        when(registerExpense.execute(any())).thenAnswer(invocation -> {
            List<RegisterExpenseCommand> commands = invocation.getArgument(0);
            return commands.stream().map(command -> new RegisteredExpense(UUID.randomUUID(), command.amount(), "ARS",
                    command.description(), FOOD_ID.equals(command.categoryId()) ? "Alimentación" : "Otros",
                    LocalDate.of(2026, 11, 19), command.messageRef())).toList();
        });
    }

    /** The commands of the only call. */
    private List<RegisterExpenseCommand> registeredCommands() {
        ArgumentCaptor<List<RegisterExpenseCommand>> commands = ArgumentCaptor.captor();
        verify(registerExpense).execute(commands.capture());
        return commands.getValue();
    }

    private static ExpenseDraft draft(String amount, String description, String categoryName) {
        return new ExpenseDraft(new BigDecimal(amount), description, categoryName);
    }

    private static Extraction.MissingAmount withoutAmount(String description) {
        return new Extraction.MissingAmount(description, null);
    }

    private void waitingFor(PendingClarification question) {
        when(pendingClarifications.find(USER_ID, Channel.TELEGRAM)).thenReturn(Optional.of(question));
    }

    private static PendingClarification lunchWithoutAmount(Instant expiresAt) {
        return PendingClarification.missingAmount(USER_ID, Channel.TELEGRAM, "almuerzo con el equipo", "almuerzo",
                "alimentacion", expiresAt);
    }

    private static Extraction amountOnly(String amount) {
        return new Extraction.Found(new ExpenseDraft(new BigDecimal(amount), null, null));
    }

    /** The only command of the only call: a single-expense message stores a list of one. */
    private RegisterExpenseCommand registeredCommand() {
        ArgumentCaptor<List<RegisterExpenseCommand>> commands = ArgumentCaptor.captor();
        verify(registerExpense).execute(commands.capture());
        return commands.getValue().getFirst();
    }

    private PendingClarification savedQuestion() {
        var question = ArgumentCaptor.forClass(PendingClarification.class);
        verify(pendingClarifications).save(question.capture());
        return question.getValue();
    }

    @Test
    void storesWhatTheModelReadAndAnswersWithASummary() {
        when(listCategories.execute()).thenReturn(CATALOG);
        when(expenseExtractor.extract("$15.000 carnicería", List.of("Alimentación", "Otros")))
                .thenReturn(new Extraction.Found(new ExpenseDraft(new BigDecimal("15000"), "carnicería", "alimentacion")));
        when(registerExpense.execute(any())).thenReturn(List.of(new RegisteredExpense(UUID.randomUUID(),
                new BigDecimal("15000.00"), "ARS", "carnicería", "Alimentación", LocalDate.of(2026, 11, 14),
                UUID.randomUUID())));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("$15.000 carnicería"));

        RegisterExpenseCommand command = registeredCommand();
        assertThat(command.userId()).isEqualTo(USER_ID);
        assertThat(command.amount()).isEqualByComparingTo("15000");
        assertThat(command.description()).isEqualTo("carnicería");
        assertThat(command.categoryId()).isEqualTo(FOOD_ID);
        assertThat(command.spentOn()).isNull();
        assertThat(command.sourceChannel()).isEqualTo(Channel.TELEGRAM);
        assertThat(command.originalMessage()).isEqualTo("$15.000 carnicería");
        assertThat(command.messageRef()).isNotNull();
        assertThat(reply).isEqualTo("✅ Registré carnicería\n💰 $15.000,00 · 🏷️ Alimentación · 📅 14/11/2026");
    }

    @Test
    void aReplyWithoutDescriptionOnlySummarizesTheExpense() {
        extractorReads(new Extraction.Found(new ExpenseDraft(new BigDecimal("3000"), null, null)));
        storingAnswers("3000.00", "Otros");

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("gasté 3000"));

        assertThat(reply).isEqualTo("✅ Registré el gasto\n💰 $3.000,00 · 🏷️ Otros · 📅 19/11/2026");
    }

    @Test
    void leavesTheCategoryEmptyWhenTheModelNamedOneThatIsNotInTheCatalog() {
        extractorReads(new Extraction.Found(new ExpenseDraft(new BigDecimal("500"), null, "Inventada")));
        storingAnswers("500.00", "Otros");

        registerExpenseFromText.replyTo(USER_ID, telegram("500 en algo"));

        assertThat(registeredCommand().categoryId()).isNull(); // the expenses module turns null into Other
    }

    @Test
    void asksForTheAmountAndRemembersTheQuestion() {
        extractorReads(new Extraction.MissingAmount("almuerzo", "Alimentación"));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("almuerzo con el equipo"));

        assertThat(reply).isEqualTo("¿Cuánto gastaste en almuerzo?");
        PendingClarification question = savedQuestion();
        assertThat(question.getOriginalMessage()).isEqualTo("almuerzo con el equipo");
        assertThat(question.getCategoryName()).isEqualTo("Alimentación");
        assertThat(question.getExpiresAt()).isEqualTo(NOW.plus(TTL));
        verifyNoInteractions(registerExpense);
    }

    @Test
    void asksWhichAmountItWasWhenThereAreSeveral() {
        extractorReads(new Extraction.AmbiguousAmount(
                List.of(new BigDecimal("5000"), new BigDecimal("3000.50"), new BigDecimal("2000")), "super", null));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("super 5000, 3000,50 o 2000"));

        assertThat(reply).isEqualTo("¿Fueron $5.000, $3.000,50 o $2.000?");
        assertThat(savedQuestion().getAmountCandidates()).hasSize(3);
        verifyNoInteractions(registerExpense);
    }

    @Test
    void asksToRephraseAndStoresNothingWhenThereIsNothingToAskAbout() {
        extractorReads(new Extraction.MissingAmount(null, null));

        assertThat(registerExpenseFromText.replyTo(USER_ID, telegram("hola")))
                .isEqualTo(RegisterExpenseFromText.REPHRASE);
        verifyNoInteractions(registerExpense);
        verify(pendingClarifications, never()).save(any());
    }

    @Test
    void anAmbiguousQuestionAcceptsAnAmountOutsideItsCandidates() {
        waitingFor(PendingClarification.ambiguousAmount(USER_ID, Channel.TELEGRAM, "super 5000 o 3000", "super", null,
                List.of(new BigDecimal("5000"), new BigDecimal("3000")), NOW.plusSeconds(60)));
        extractorReads(amountOnly("7000"));
        storingAnswers("7000.00", "Otros");

        registerExpenseFromText.replyTo(USER_ID, telegram("7000"));

        assertThat(registeredCommand().amount()).isEqualByComparingTo("7000");
        verify(pendingClarifications).delete(USER_ID, Channel.TELEGRAM);
    }

    @Test
    void anAmountAloneCompletesTheExpenseThatWasWaiting() {
        waitingFor(lunchWithoutAmount(NOW.plusSeconds(60)));
        extractorReads(amountOnly("8000"));
        storingAnswers("8000.00", "Alimentación");

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("8000"));

        RegisterExpenseCommand command = registeredCommand();
        assertThat(command.amount()).isEqualByComparingTo("8000");
        assertThat(command.description()).isEqualTo("almuerzo");
        assertThat(command.categoryId()).isEqualTo(FOOD_ID);
        assertThat(command.originalMessage()).isEqualTo("almuerzo con el equipo");
        assertThat(reply).isEqualTo("✅ Registré almuerzo\n💰 $8.000,00 · 🏷️ Alimentación · 📅 19/11/2026");
        verify(pendingClarifications).delete(USER_ID, Channel.TELEGRAM);
    }

    @Test
    void aNewExpenseIsStoredAndTheQuestionDropped() {
        waitingFor(lunchWithoutAmount(NOW.plusSeconds(60)));
        extractorReads(new Extraction.Found(new ExpenseDraft(new BigDecimal("3000"), "nafta", "Transporte")));
        storingAnswers("3000.00", "Otros");

        registerExpenseFromText.replyTo(USER_ID, telegram("3000 de nafta"));

        RegisterExpenseCommand command = registeredCommand();
        assertThat(command.description()).isEqualTo("nafta");
        assertThat(command.originalMessage()).isEqualTo("3000 de nafta");
        verify(pendingClarifications).delete(USER_ID, Channel.TELEGRAM);
    }

    @Test
    void aNewExpenseWithoutAmountReplacesTheQuestion() {
        waitingFor(lunchWithoutAmount(NOW.plusSeconds(60)));
        extractorReads(new Extraction.MissingAmount("nafta", null));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("cargué nafta"));

        assertThat(reply).isEqualTo("¿Cuánto gastaste en nafta?");
        assertThat(savedQuestion().getDescription()).isEqualTo("nafta");
        verifyNoInteractions(registerExpense);
    }

    @Test
    void anythingElseRepeatsTheQuestion() {
        waitingFor(lunchWithoutAmount(NOW.plusSeconds(60)));
        extractorReads(new Extraction.MissingAmount(null, null));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("no sé"));

        assertThat(reply).isEqualTo("No entendí el monto. ¿Cuánto gastaste en almuerzo?");
        verifyNoInteractions(registerExpense);
        verify(pendingClarifications, never()).save(any());
        verify(pendingClarifications, never()).delete(any(), any());
    }

    @Test
    void anAnswerTheExpenseRulesRejectRepeatsTheQuestionAndKeepsIt() {
        waitingFor(lunchWithoutAmount(NOW.plusSeconds(60)));
        extractorReads(amountOnly("0"));
        when(registerExpense.execute(any())).thenThrow(new IllegalArgumentException("Amount must be positive"));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("0"));

        assertThat(reply).isEqualTo("No entendí el monto. ¿Cuánto gastaste en almuerzo?");
        verify(pendingClarifications, never()).delete(any(), any());
    }

    @Test
    void anExpiredQuestionIsIgnored() {
        waitingFor(lunchWithoutAmount(NOW)); // expiry is exclusive
        extractorReads(amountOnly("8000"));
        storingAnswers("8000.00", "Otros");

        registerExpenseFromText.replyTo(USER_ID, telegram("8000"));

        RegisterExpenseCommand command = registeredCommand();
        assertThat(command.description()).isNull();
        assertThat(command.originalMessage()).isEqualTo("8000");
    }

    @Test
    void asksToRephraseWhenTheExpenseRulesRejectWhatTheModelRead() {
        extractorReads(new Extraction.Found(new ExpenseDraft(BigDecimal.ZERO, null, null)));
        when(registerExpense.execute(any())).thenThrow(new IllegalArgumentException("Amount must be positive"));

        assertThat(registerExpenseFromText.replyTo(USER_ID, telegram("gasté 0")))
                .isEqualTo(RegisterExpenseFromText.REPHRASE);
    }

    @Test
    void tellsTheUserToTryAgainWhenTheExtractorFailsAndKeepsTheQuestion() {
        waitingFor(lunchWithoutAmount(NOW.plusSeconds(60)));
        when(listCategories.execute()).thenReturn(CATALOG);
        when(expenseExtractor.extract(any(), any())).thenThrow(new IllegalStateException("401 from the provider"));

        assertThat(registerExpenseFromText.replyTo(USER_ID, telegram("8000")))
                .isEqualTo(RegisterExpenseFromText.TRY_AGAIN);
        verifyNoInteractions(registerExpense);
        verify(pendingClarifications, never()).delete(any(), any());
    }

    @Test
    void asksForTextWhenTheMessageOnlyCarriesAnAttachment() {
        var photo = new Attachment(AttachmentType.IMAGE, "image/jpeg", new byte[]{1});
        var message = new IncomingMessage(Channel.TELEGRAM, "42", "101", null, List.of(photo));

        assertThat(registerExpenseFromText.replyTo(USER_ID, message)).isEqualTo(RegisterExpenseFromText.ONLY_TEXT);
        verifyNoInteractions(listCategories, expenseExtractor, registerExpense, pendingClarifications, llmUsageQuota);
    }

    @Test
    void aCorrectionGoesToTheRecentExpenseItChanges() {
        var correction = new Extraction.Correction(new BigDecimal("15500"), null, null, null);
        extractorReads(correction);
        when(correctRecentExpense.replyTo(USER_ID, Channel.TELEGRAM, correction, CATALOG)).thenReturn("Corregí …");

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("no, eran 15500"));

        assertThat(reply).isEqualTo("Corregí …");
        verifyNoInteractions(registerExpense);
    }

    @Test
    void anAmountOnlyCorrectionAnswersTheWaitingQuestion() {
        // "eran 15000" reads as a correction on its own; while the bot waits for an amount, it is the answer
        waitingFor(lunchWithoutAmount(NOW.plus(TTL)));
        extractorReads(new Extraction.Correction(new BigDecimal("15000"), null, null, null));
        storingAnswers("15000.00", "Alimentación");

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("eran 15000"));

        RegisterExpenseCommand command = registeredCommand();
        assertThat(command.amount()).isEqualByComparingTo("15000");
        assertThat(command.description()).isEqualTo("almuerzo");
        assertThat(command.originalMessage()).isEqualTo("almuerzo con el equipo");
        assertThat(reply).isEqualTo("✅ Registré almuerzo\n💰 $15.000,00 · 🏷️ Alimentación · 📅 19/11/2026");
        verify(pendingClarifications).delete(USER_ID, Channel.TELEGRAM);
        verify(correctRecentExpense, never()).replyTo(any(), any(), any(), any());
    }

    @Test
    void anyOtherCorrectionAsksToAnswerTheWaitingQuestionFirst() {
        // "categoría ocio" may be meant for the lunch still waiting, which is not stored: nothing is changed
        waitingFor(lunchWithoutAmount(NOW.plus(TTL)));
        extractorReads(new Extraction.Correction(null, null, "Ocio", null));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("categoría ocio"));

        assertThat(reply).isEqualTo("Antes de corregir, respondé esta pregunta y después mandame la corrección de "
                + "nuevo. ¿Cuánto gastaste en almuerzo?");
        verify(correctRecentExpense, never()).replyTo(any(), any(), any(), any());
        verifyNoInteractions(registerExpense);
        verify(pendingClarifications, never()).delete(any(), any());
    }

    @Test
    void overTheQuotaTheMessageNeverReachesTheModel() {
        when(llmUsageQuota.tryConsume(USER_ID)).thenReturn(false);
        when(llmUsageQuota.dailyLimit()).thenReturn(50);

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("$15.000 carnicería"));

        assertThat(reply).isEqualTo("Llegaste al límite de 50 mensajes por hoy. Se renueva a las 00:00.");
        verifyNoInteractions(expenseExtractor, listCategories, pendingClarifications, registerExpense,
                correctRecentExpense);
    }

    @Test
    void theAnswerToWhichExpenseToCorrectNeverReachesTheExtractor() {
        when(correctRecentExpense.resolvePending(USER_ID, Channel.TELEGRAM, "el segundo"))
                .thenReturn(Optional.of("✏️ Corregí nafta YPF"));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("el segundo"));

        assertThat(reply).isEqualTo("✏️ Corregí nafta YPF");
        verifyNoInteractions(expenseExtractor, registerExpense, pendingClarifications);
    }

    @Test
    void aMessageThatIsNotAboutThePendingCorrectionIsReadAsUsual() {
        // resolvePending answers empty (the mock's default): nothing was waiting, or the message was about something else
        extractorReads(new Extraction.Found(new ExpenseDraft(new BigDecimal("3000"), "uber", null)));
        storingAnswers("3000.00", "Otros");

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("gasté 3000 en uber"));

        assertThat(reply).startsWith("✅ Registré uber");
    }

    @Test
    void tellsTheUserToTryAgainWhenReadingThePickFails() {
        when(correctRecentExpense.resolvePending(any(), any(), any())).thenThrow(new IllegalStateException("timeout"));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("el segundo"));

        assertThat(reply).isEqualTo(RegisterExpenseFromText.TRY_AGAIN);
        verifyNoInteractions(expenseExtractor);
    }

    @Test
    void overTheQuotaNoPendingCorrectionIsResolved() {
        when(llmUsageQuota.tryConsume(USER_ID)).thenReturn(false);

        registerExpenseFromText.replyTo(USER_ID, telegram("el segundo"));

        verify(correctRecentExpense, never()).resolvePending(any(), any(), any());
    }

    @Test
    void storesEachSeparatePurchaseInOneCallAndRepliesWithOneSummary() {
        extractorReads(new Extraction.SeveralPurchases(List.of(draft("5000", "nafta", null),
                draft("1500", "café", "alimentacion"), draft("800", "diario", null)), List.of()));
        storingEach();

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("nafta 5000, café 1500, diario 800"));

        List<RegisterExpenseCommand> commands = registeredCommands();
        assertThat(commands).extracting(RegisterExpenseCommand::description)
                .containsExactly("nafta", "café", "diario");
        assertThat(commands).extracting(RegisterExpenseCommand::categoryId).containsExactly(null, FOOD_ID, null);
        assertThat(commands).extracting(RegisterExpenseCommand::originalMessage)
                .containsOnly("nafta 5000, café 1500, diario 800");
        // the same ref for the whole message, so a correction can tell they came together
        assertThat(commands).extracting(RegisterExpenseCommand::messageRef).doesNotContainNull()
                .containsOnly(commands.getFirst().messageRef());
        assertThat(reply).isEqualTo("""
                ✅ Registré 3 gastos:
                • nafta · $5.000 · Otros
                • café · $1.500 · Alimentación
                • diario · $800 · Otros
                Total $7.300""");
        verify(pendingClarifications, never()).save(any());
        verify(pendingClarifications, never()).delete(any(), any());
    }

    @Test
    void storesThePurchasesWithAnAmountAndAsksForTheOnlyOneWithout() {
        extractorReads(new Extraction.SeveralPurchases(List.of(draft("5000", "nafta", null),
                draft("1500", "café", null)), List.of(new Extraction.MissingAmount("fideos", "alimentacion"))));
        storingEach();

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("nafta 5000, café 1500 y fideos"));

        assertThat(registeredCommands()).hasSize(2);
        assertThat(reply).endsWith("Total $6.500\n\n¿Cuánto gastaste en fideos?");
        PendingClarification question = savedQuestion();
        assertThat(question.getDescription()).isEqualTo("fideos");
        assertThat(question.getCategoryName()).isEqualTo("alimentacion");
        assertThat(question.getOriginalMessage()).isEqualTo("nafta 5000, café 1500 y fideos");
        assertThat(question.getExpiresAt()).isEqualTo(NOW.plus(TTL));
    }

    @Test
    void oneStoredPurchaseReadsLikeASingleExpense() {
        extractorReads(new Extraction.SeveralPurchases(List.of(draft("5000", "nafta", null)),
                List.of(withoutAmount("fideos"))));
        storingEach();

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("nafta 5000 y fideos"));

        assertThat(reply).isEqualTo(
                "✅ Registré nafta\n💰 $5.000,00 · 🏷️ Otros · 📅 19/11/2026\n\n¿Cuánto gastaste en fideos?");
    }

    @Test
    void saysWhichPurchasesWereNotStoredInsteadOfAskingForEach() {
        extractorReads(new Extraction.SeveralPurchases(List.of(draft("1500", "café", null)),
                List.of(withoutAmount("fideos"), withoutAmount("paleta"), withoutAmount("queso"))));
        storingEach();

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("café 1500, fideos, paleta y queso"));

        assertThat(reply).endsWith("\n\nNo registré fideos, paleta ni queso porque no tenían monto. "
                + "Mandámelos con el monto.");
        verify(pendingClarifications, never()).save(any());
    }

    @Test
    void storesNothingWhenNoPurchaseHasAnAmount() {
        extractorReads(new Extraction.SeveralPurchases(List.of(),
                List.of(withoutAmount("fideos"), withoutAmount("paleta"))));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("fideos y paleta"));

        assertThat(reply).isEqualTo("No registré fideos ni paleta porque no tenían monto. Mandámelos con el monto.");
        verifyNoInteractions(registerExpense);
        verify(pendingClarifications, never()).save(any());
    }

    @Test
    void refusesAMessageWithMorePurchasesThanTheLimit() {
        List<ExpenseDraft> items = IntStream.rangeClosed(1, RegisterExpenseFromText.MAX_PURCHASES)
                .mapToObj(i -> draft("100", "item " + i, null)).toList();
        extractorReads(new Extraction.SeveralPurchases(items, List.of(withoutAmount("uno más"))));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("una lista larga"));

        assertThat(reply).isEqualTo("Puedo registrar hasta 20 gastos por mensaje. Mandámelos en partes.");
        verifyNoInteractions(registerExpense);
    }

    @Test
    void asksToRephraseAndAsksNothingWhenTheRulesRejectOnePurchase() {
        extractorReads(new Extraction.SeveralPurchases(List.of(draft("5000", "nafta", null), draft("0", "café", null)),
                List.of(withoutAmount("fideos"))));
        when(registerExpense.execute(any())).thenThrow(new IllegalArgumentException("Amount must be positive"));

        String reply = registerExpenseFromText.replyTo(USER_ID, telegram("nafta 5000, café 0 y fideos"));

        assertThat(reply).isEqualTo(RegisterExpenseFromText.REPHRASE);
        verify(pendingClarifications, never()).save(any());
    }

    @Test
    void severalPurchasesWhileAQuestionWaitsAreNewExpensesAndDropTheQuestion() {
        waitingFor(lunchWithoutAmount(NOW.plusSeconds(60)));
        extractorReads(new Extraction.SeveralPurchases(List.of(draft("5000", "nafta", null),
                draft("1500", "café", null)), List.of()));
        storingEach();

        registerExpenseFromText.replyTo(USER_ID, telegram("nafta 5000 y café 1500"));

        assertThat(registeredCommands()).extracting(RegisterExpenseCommand::originalMessage)
                .containsOnly("nafta 5000 y café 1500");
        verify(pendingClarifications).delete(USER_ID, Channel.TELEGRAM);
        verify(pendingClarifications, never()).save(any());
    }
}
