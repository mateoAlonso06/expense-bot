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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("mocks")
class CorrectRecentExpenseTest {
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID FOOD_ID = UUID.randomUUID();
    private static final UUID FUN_ID = UUID.randomUUID();
    private static final List<CategoryView> CATALOG = List.of(
            new CategoryView(FOOD_ID, "Alimentación"),
            new CategoryView(FUN_ID, "Ocio"),
            new CategoryView(UUID.randomUUID(), "Otros"));
    private static final Instant NOW = Instant.parse("2026-11-25T12:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(30);
    private static final Duration PENDING_TTL = Duration.ofMinutes(10);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    @Mock
    private ListRecentExpensesUseCase listRecentExpenses;
    @Mock
    private EditExpenseUseCase editExpense;
    @Mock
    private CandidatePicker candidatePicker;

    private final InMemoryPendingCorrectionRepository pendingCorrections = new InMemoryPendingCorrectionRepository();
    private CorrectRecentExpense correctRecentExpense;

    @BeforeEach
    void createTheService() {
        correctRecentExpense = new CorrectRecentExpense(listRecentExpenses, editExpense, pendingCorrections,
                candidatePicker, Clock.fixed(NOW, ZoneOffset.UTC), WINDOW, PENDING_TTL);
    }

    /** An expense from a message of its own. */
    private static RegisteredExpense stored(String amount, String description, String categoryName) {
        return stored(amount, description, categoryName, UUID.randomUUID());
    }

    private static RegisteredExpense stored(String amount, String description, String categoryName, UUID messageRef) {
        return new RegisteredExpense(UUID.randomUUID(), new BigDecimal(amount), "ARS", description, categoryName,
                TODAY, messageRef);
    }

    private static Extraction.Correction correction(String amount, String description, String category,
                                                    String reference) {
        return new Extraction.Correction(amount == null ? null : new BigDecimal(amount), description, category,
                reference);
    }

    /** The recent expenses, newest first, as the expenses module returns them. */
    private void recentAre(RegisteredExpense... expenses) {
        when(listRecentExpenses.execute(USER_ID, Channel.TELEGRAM, NOW.minus(WINDOW))).thenReturn(List.of(expenses));
    }

    private void editingAnswers(RegisteredExpense corrected) {
        when(editExpense.execute(any())).thenReturn(corrected);
    }

    private EditExpenseCommand editCommand() {
        var command = ArgumentCaptor.forClass(EditExpenseCommand.class);
        verify(editExpense).execute(command.capture());
        return command.getValue();
    }

    private String reply(Extraction.Correction correction) {
        return correctRecentExpense.replyTo(USER_ID, Channel.TELEGRAM, correction, CATALOG);
    }

    @Test
    void withoutAReferenceCorrectsTheMostRecentExpense() {
        var newest = stored("15000", "carnicería", "Alimentación");
        recentAre(newest, stored("3000", "uber", "Transporte"));
        editingAnswers(stored("15500", "carnicería", "Alimentación"));

        String reply = reply(correction("15500", null, null, null));

        EditExpenseCommand command = editCommand();
        assertThat(command.userId()).isEqualTo(USER_ID);
        assertThat(command.expenseId()).isEqualTo(newest.id());
        assertThat(command.amount()).isEqualByComparingTo("15500");
        assertThat(command.description()).isNull();
        assertThat(command.categoryId()).isNull();
        assertThat(reply).isEqualTo("✏️ Corregí carnicería\n💰 $15.500,00 · 🏷️ Alimentación · 📅 25/11/2026");
    }

    @Test
    void changesTheCategoryByItsCatalogId() {
        recentAre(stored("15000", "carnicería", "Alimentación"));
        editingAnswers(stored("15000", "carnicería", "Ocio"));

        String reply = reply(correction(null, null, "ocio", null));

        assertThat(editCommand().categoryId()).isEqualTo(FUN_ID);
        assertThat(reply).isEqualTo("✏️ Corregí carnicería\n💰 $15.000,00 · 🏷️ Ocio · 📅 25/11/2026");
    }

    @Test
    void withAReferenceCorrectsTheOnlyRecentExpenseItNamesEvenIfItIsNotTheLast() {
        var fuel = stored("5000", "Nafta YPF", "Transporte");
        recentAre(stored("15000", "carnicería", "Alimentación"), fuel);
        editingAnswers(stored("3500", "Nafta YPF", "Transporte"));

        // the article is dropped and case and accents are ignored
        String reply = reply(correction("3500", null, null, "la NAFTA"));

        assertThat(editCommand().expenseId()).isEqualTo(fuel.id());
        assertThat(reply).isEqualTo("✏️ Corregí Nafta YPF\n💰 $3.500,00 · 🏷️ Transporte · 📅 25/11/2026");
    }

    @Test
    void listsTheRecentExpensesTheReferenceNamesOldestFirstAndAsksWhichOne() {
        // newest first, as the expenses module returns them: YPF was stored after Shell
        recentAre(stored("5000", "nafta YPF", "Transporte"), stored("4000", "nafta Shell", "Transporte"));

        String reply = reply(correction("3500", null, null, "la nafta"));

        verifyNoInteractions(editExpense);
        assertThat(reply).isEqualTo("""
                🔎 Encontré varios gastos recientes de «la nafta»:
                1. nafta Shell · $4.000
                2. nafta YPF · $5.000
                ¿Cuál querés corregir? Respondé con el número o describilo.""");
    }

    @Test
    void keepsTheCorrectionAndTheListedOptionsUntilTheUserPicksOne() {
        var ypf = stored("5000", "nafta YPF", "Transporte");
        var shell = stored("4000", "nafta Shell", "Transporte");
        recentAre(ypf, shell);

        reply(correction("3500", null, "ocio", "la nafta"));

        PendingCorrection pending = pendingCorrections.find(USER_ID, Channel.TELEGRAM).orElseThrow();
        assertThat(pending.getAmount()).isEqualByComparingTo("3500");
        assertThat(pending.getDescription()).isNull();
        assertThat(pending.getCategoryId()).isEqualTo(FUN_ID);
        // option 1 is the oldest, as listed
        assertThat(pending.getCandidateIds()).containsExactly(shell.id(), ypf.id());
        assertThat(pending.getOptions()).isEqualTo("1. nafta Shell · $4.000\n2. nafta YPF · $5.000");
        assertThat(pending.getExpiresAt()).isEqualTo(NOW.plus(PENDING_TTL));
    }

    @Test
    void aSingleMatchKeepsNothingPending() {
        recentAre(stored("15000", "carnicería", "Alimentación"));
        editingAnswers(stored("15500", "carnicería", "Alimentación"));

        reply(correction("15500", null, null, "carnicería"));

        assertThat(pendingCorrections.find(USER_ID, Channel.TELEGRAM)).isEmpty();
    }

    @Test
    void listsTheRecentExpensesWhenTheReferenceNamesNone() {
        recentAre(stored("3000", "uber", "Transporte"), stored("800", null, "Otros"));

        String reply = reply(correction("3500", null, null, "la nafta"));

        verifyNoInteractions(editExpense);
        // an expense without a description shows its category
        assertThat(reply).isEqualTo(
                "No encontré un gasto reciente de «la nafta». Los recientes son: uber ($3.000), Otros ($800).");
    }

    @Test
    void aReferenceThatIsOnlyAnArticleIsNoReference() {
        var newest = stored("15000", "carnicería", "Alimentación");
        recentAre(newest, stored("3000", "uber", "Transporte"));
        editingAnswers(stored("15500", "carnicería", "Alimentación"));

        reply(correction("15500", null, null, "la"));

        assertThat(editCommand().expenseId()).isEqualTo(newest.id());
    }

    @Test
    void withoutAReferenceAsksWhichExpenseOfTheLastMessageWhenItStoredSeveral() {
        UUID messageRef = UUID.randomUUID();
        var coffee = stored("1500", "café", "Alimentación", messageRef);
        var fuel = stored("5000", "nafta", "Transporte", messageRef);
        // the expense of an earlier message is not an option
        recentAre(coffee, fuel, stored("3000", "uber", "Transporte"));

        String reply = reply(correction("6000", null, null, null));

        verifyNoInteractions(editExpense);
        assertThat(reply).isEqualTo("""
                🔎 Ese mensaje registró 2 gastos:
                1. nafta · $5.000
                2. café · $1.500
                ¿Cuál querés corregir? Respondé con el número o describilo.""");
        PendingCorrection pending = pendingCorrections.find(USER_ID, Channel.TELEGRAM).orElseThrow();
        assertThat(pending.getCandidateIds()).containsExactly(fuel.id(), coffee.id());
        assertThat(pending.getAmount()).isEqualByComparingTo("6000");
    }

    @Test
    void withoutAReferenceCorrectsTheLastExpenseWhenOnlyAnEarlierMessageStoredSeveral() {
        UUID messageRef = UUID.randomUUID();
        var newest = stored("3000", "uber", "Transporte");
        recentAre(newest, stored("1500", "café", "Alimentación", messageRef),
                stored("5000", "nafta", "Transporte", messageRef));
        editingAnswers(stored("3500", "uber", "Transporte"));

        reply(correction("3500", null, null, null));

        assertThat(editCommand().expenseId()).isEqualTo(newest.id());
    }

    @Test
    void aReferencePicksOneExpenseOfAMessageThatStoredSeveral() {
        UUID messageRef = UUID.randomUUID();
        var fuel = stored("5000", "nafta", "Transporte", messageRef);
        recentAre(stored("1500", "café", "Alimentación", messageRef), fuel);
        editingAnswers(stored("6000", "nafta", "Transporte"));

        reply(correction("6000", null, null, "la nafta"));

        assertThat(editCommand().expenseId()).isEqualTo(fuel.id());
    }

    @Test
    void expensesStoredBeforeTheMessageRefExistedAreNotTakenAsOneMessage() {
        var newest = stored("1500", "café", "Alimentación", null);
        recentAre(newest, stored("5000", "nafta", "Transporte", null));
        editingAnswers(stored("2000", "café", "Alimentación"));

        reply(correction("2000", null, null, null));

        assertThat(editCommand().expenseId()).isEqualTo(newest.id());
    }

    @Test
    void saysSoWhenThereIsNoRecentExpense() {
        recentAre();

        assertThat(reply(correction("15500", null, null, null))).isEqualTo(CorrectRecentExpense.NO_RECENT);
        verifyNoInteractions(editExpense);
    }

    @Test
    void onlyTheEditableFieldsCanChange() {
        // "cambiá la fecha a ayer": nothing editable, so nothing is even looked up
        assertThat(reply(correction(null, null, null, null))).isEqualTo(CorrectRecentExpense.NOT_EDITABLE);
        verifyNoInteractions(listRecentExpenses, editExpense);
    }

    @Test
    void listsTheCategoriesWhenTheNewOneIsNotInTheCatalog() {
        String reply = reply(correction(null, null, "mascotas", null));

        assertThat(reply).isEqualTo("No tengo la categoría «mascotas». Las disponibles son: Alimentación, Ocio, Otros.");
        verifyNoInteractions(listRecentExpenses, editExpense);
    }

    @Test
    void saysSoWhenTheExpenseRulesRejectTheNewValue() {
        recentAre(stored("15000", "carnicería", "Alimentación"));
        when(editExpense.execute(any())).thenThrow(new IllegalArgumentException("Amount must be greater than zero"));

        assertThat(reply(correction("0", null, null, null))).isEqualTo(CorrectRecentExpense.INVALID);
    }

    @Test
    void saysThereIsNothingRecentWhenTheExpenseWasDeletedMeanwhile() {
        var gone = stored("15000", "carnicería", "Alimentación");
        recentAre(gone);
        when(editExpense.execute(any())).thenThrow(new ExpenseNotFoundException(gone.id()));

        assertThat(reply(correction("15500", null, null, null))).isEqualTo(CorrectRecentExpense.NO_RECENT);
    }

    @Test
    void namesTheExpenseGenericallyWhenItHasNoDescription() {
        recentAre(stored("500", null, "Otros"));
        editingAnswers(stored("600", null, "Otros"));

        assertThat(reply(correction("600", null, null, null)))
                .isEqualTo("✏️ Corregí el gasto\n💰 $600,00 · 🏷️ Otros · 📅 25/11/2026");
    }

    // --- the answer to "which one?" ---

    private static final UUID SHELL_ID = UUID.randomUUID();
    private static final UUID YPF_ID = UUID.randomUUID();
    private static final String OPTIONS = "1. nafta Shell · $4.000\n2. nafta YPF · $5.000";

    /** "la nafta eran 3500, categoría ocio" named both, and the bot asked which one. */
    private void waitingForWhichOne(Instant expiresAt) {
        pendingCorrections.save(PendingCorrection.create(USER_ID, Channel.TELEGRAM, new BigDecimal("3500"), null,
                FUN_ID, List.of(SHELL_ID, YPF_ID), OPTIONS, expiresAt));
    }

    private void theModelPicks(String reply, Pick pick) {
        when(candidatePicker.pick(reply, OPTIONS)).thenReturn(pick);
    }

    private Optional<String> answer(String reply) {
        return correctRecentExpense.resolvePending(USER_ID, Channel.TELEGRAM, reply);
    }

    @Test
    void theChosenOptionGetsTheStoredCorrectionAndNothingStaysPending() {
        waitingForWhichOne(NOW.plus(PENDING_TTL));
        theModelPicks("el segundo", new Pick.Chosen(2));
        editingAnswers(stored("3500", "nafta YPF", "Ocio"));

        var reply = answer("el segundo");

        EditExpenseCommand command = editCommand();
        assertThat(command.userId()).isEqualTo(USER_ID);
        assertThat(command.expenseId()).isEqualTo(YPF_ID);
        assertThat(command.amount()).isEqualByComparingTo("3500");
        assertThat(command.description()).isNull();
        assertThat(command.categoryId()).isEqualTo(FUN_ID);
        assertThat(reply).contains("✏️ Corregí nafta YPF\n💰 $3.500,00 · 🏷️ Ocio · 📅 25/11/2026");
        assertThat(pendingCorrections.find(USER_ID, Channel.TELEGRAM)).isEmpty();
    }

    @Test
    void aReplyThatDoesNotSingleOneOutRepeatsTheOptionsAndKeepsWaiting() {
        waitingForWhichOne(NOW.plus(PENDING_TTL));
        theModelPicks("la nafta", new Pick.Unclear());

        var reply = answer("la nafta");

        verifyNoInteractions(editExpense);
        assertThat(reply).contains("""
                🤔 No me quedó claro cuál.
                1. nafta Shell · $4.000
                2. nafta YPF · $5.000
                ¿Cuál querés corregir? Respondé con el número o describilo.""");
        assertThat(pendingCorrections.find(USER_ID, Channel.TELEGRAM)).isPresent();
    }

    @Test
    void aNumberOutsideTheOptionsIsReadAsUnclear() {
        waitingForWhichOne(NOW.plus(PENDING_TTL));
        theModelPicks("el tercero", new Pick.Chosen(3));

        var reply = answer("el tercero");

        verifyNoInteractions(editExpense);
        assertThat(reply).hasValueSatisfying(text -> assertThat(text).startsWith("🤔 No me quedó claro cuál."));
        assertThat(pendingCorrections.find(USER_ID, Channel.TELEGRAM)).isPresent();
    }

    @Test
    void aReplyAboutSomethingElseDropsTheCorrectionAndIsLeftToTheCaller() {
        waitingForWhichOne(NOW.plus(PENDING_TTL));
        theModelPicks("gasté 3000 en uber", new Pick.Other());

        var reply = answer("gasté 3000 en uber");

        verifyNoInteractions(editExpense);
        assertThat(reply).isEmpty();
        assertThat(pendingCorrections.find(USER_ID, Channel.TELEGRAM)).isEmpty();
    }

    @Test
    void withNothingWaitingTheModelIsNotAsked() {
        assertThat(answer("el segundo")).isEmpty();
        verifyNoInteractions(candidatePicker, editExpense);
    }

    @Test
    void anExpiredCorrectionIsIgnored() {
        waitingForWhichOne(NOW);

        assertThat(answer("el segundo")).isEmpty();
        verifyNoInteractions(candidatePicker, editExpense);
    }

    @Test
    void saysThereIsNothingRecentWhenTheChosenExpenseWasDeletedMeanwhile() {
        waitingForWhichOne(NOW.plus(PENDING_TTL));
        theModelPicks("2", new Pick.Chosen(2));
        when(editExpense.execute(any())).thenThrow(new ExpenseNotFoundException(YPF_ID));

        assertThat(answer("2")).contains(CorrectRecentExpense.NO_RECENT);
        assertThat(pendingCorrections.find(USER_ID, Channel.TELEGRAM)).isEmpty();
    }

    @Test
    void aCorrectionThatNamedSeveralIsAppliedToTheOneTheNextMessagePicks() {
        // the bug in #61: the name-only answer used to become a new expense
        var amanda = stored("9000", "yerba amanda", "Alimentación");
        var playadito = stored("10000", "yerba playadito", "Alimentación");
        recentAre(playadito, amanda);
        reply(correction("5000", null, null, "yerba"));
        when(candidatePicker.pick("en yerba playadito", "1. yerba amanda · $9.000\n2. yerba playadito · $10.000"))
                .thenReturn(new Pick.Chosen(2));
        editingAnswers(stored("5000", "yerba playadito", "Alimentación"));

        var reply = answer("en yerba playadito");

        EditExpenseCommand command = editCommand();
        assertThat(command.expenseId()).isEqualTo(playadito.id());
        assertThat(command.amount()).isEqualByComparingTo("5000");
        assertThat(reply).hasValueSatisfying(text -> assertThat(text).startsWith("✏️ Corregí yerba playadito"));
    }
}
