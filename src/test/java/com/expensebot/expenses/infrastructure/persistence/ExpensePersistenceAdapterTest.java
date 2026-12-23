package com.expensebot.expenses.infrastructure.persistence;

import com.expensebot.accounts.Channel;
import com.expensebot.expenses.ExpenseCursor;
import com.expensebot.expenses.ExpensePage;
import com.expensebot.expenses.Granularity;
import com.expensebot.expenses.application.CategorySpending;
import com.expensebot.expenses.application.ListedExpense;
import com.expensebot.expenses.application.PeriodSpending;
import com.expensebot.expenses.domain.Category;
import com.expensebot.expenses.domain.Expense;
import com.expensebot.expenses.domain.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Import(ExpensePersistenceAdapter.class)
@Tag("persistence")
class ExpensePersistenceAdapterTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 13);
    private static final LocalDate MONTH_START = LocalDate.of(2026, 11, 1);
    private static final LocalDate MONTH_END = LocalDate.of(2026, 11, 30);
    private static final Instant NOW = Instant.parse("2026-11-25T12:00:00Z");
    private static final Instant SINCE = NOW.minusSeconds(30 * 60);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    private ExpensePersistenceAdapter adapter;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID userId;

    @BeforeEach
    void createTheUser() {
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO user_profile (id, email) VALUES (?, ?)", userId, userId + "@example.com");
    }

    private Expense expense(UUID owner, UUID categoryId, String amount, String description) {
        return expense(owner, categoryId, amount, description, Channel.TELEGRAM);
    }

    private Expense expense(UUID owner, UUID categoryId, String amount, String description, Channel channel) {
        var money = new Money(new BigDecimal(amount), Currency.getInstance("ARS"));
        return Expense.create(owner, categoryId, money, description, DAY, channel, "$15.000 carnicería",
                UUID.randomUUID());
    }

    /** Saves the expense as stored {@code minutesAgo} before {@link #NOW}: the database sets the real time, so
     * it is replaced by hand. */
    private Expense storedMinutesAgo(Expense expense, int minutesAgo) {
        adapter.save(expense);
        jdbc.update("UPDATE expense SET created_at = ? WHERE id = ?",
                OffsetDateTime.ofInstant(NOW.minusSeconds(minutesAgo * 60L), ZoneOffset.UTC), expense.getId());
        return expense;
    }

    private void spent(UUID owner, UUID categoryId, String amount, LocalDate spentOn) {
        var money = new Money(new BigDecimal(amount), Currency.getInstance("ARS"));
        adapter.save(Expense.create(owner, categoryId, money, "kiosco", spentOn, Channel.TELEGRAM, "kiosco",
                UUID.randomUUID()));
    }

    /** Stored on {@code spentOn} at an exact {@code createdAt}, the two columns that order the history. */
    private UUID listed(UUID owner, String description, String amount, LocalDate spentOn, Instant createdAt) {
        var money = new Money(new BigDecimal(amount), Currency.getInstance("ARS"));
        var expense = Expense.create(owner, food(), money, description, spentOn, Channel.TELEGRAM, "mensaje original",
                UUID.randomUUID());
        adapter.save(expense);
        jdbc.update("UPDATE expense SET created_at = ? WHERE id = ?",
                OffsetDateTime.ofInstant(createdAt, ZoneOffset.UTC), expense.getId());
        return expense.getId();
    }

    private static ExpenseCursor positionOf(ListedExpense expense) {
        return new ExpenseCursor(expense.item().spentOn(), expense.createdAt(), expense.item().id());
    }

    private static List<UUID> ids(List<ListedExpense> expenses) {
        return expenses.stream().map(expense -> expense.item().id()).toList();
    }

    private UUID food() {
        return jdbc.queryForObject("SELECT id FROM category WHERE name = 'Alimentación'", UUID.class);
    }

    private UUID anotherUser() {
        UUID other = UUID.randomUUID();
        jdbc.update("INSERT INTO user_profile (id, email) VALUES (?, ?)", other, other + "@example.com");
        return other;
    }

    @Test
    void storesTheExpenseWithEveryField() {
        var expense = expense(userId, Category.OTHER_ID, "15000", "carnicería");

        adapter.save(expense);

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM expense WHERE id = ?", expense.getId());
        assertThat(row.get("user_id")).isEqualTo(userId);
        assertThat(row.get("category_id")).isEqualTo(Category.OTHER_ID);
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("15000.00");
        assertThat(row.get("currency")).isEqualTo("ARS");
        assertThat(row.get("description")).isEqualTo("carnicería");
        assertThat(((Date) row.get("spent_on")).toLocalDate()).isEqualTo(DAY);
        assertThat(row.get("source_channel")).isEqualTo("TELEGRAM");
        assertThat(row.get("original_message")).isEqualTo("$15.000 carnicería");
        assertThat(row.get("message_ref")).isEqualTo(expense.getMessageRef());
        assertThat(row.get("created_at")).isNotNull();
    }

    @Test
    void storesAnExpenseWithoutDescription() {
        var expense = expense(userId, Category.OTHER_ID, "100", null);

        adapter.save(expense);

        assertThat(jdbc.queryForObject("SELECT description FROM expense WHERE id = ?", String.class, expense.getId()))
                .isNull();
    }

    @Test
    void rejectsAnExpenseForAUserThatDoesNotExist() {
        assertThatThrownBy(() -> adapter.save(expense(UUID.randomUUID(), Category.OTHER_ID, "100", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsAnExpenseWithACategoryThatDoesNotExist() {
        assertThatThrownBy(() -> adapter.save(expense(userId, UUID.randomUUID(), "100", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsAnExpenseOfItsOwnerWithEveryField() {
        var stored = expense(userId, Category.OTHER_ID, "15000", "carnicería");
        adapter.save(stored);

        var found = adapter.findByIdAndUserId(stored.getId(), userId);

        assertThat(found).hasValueSatisfying(expense -> {
            assertThat(expense.getId()).isEqualTo(stored.getId());
            assertThat(expense.getUserId()).isEqualTo(userId);
            assertThat(expense.getCategoryId()).isEqualTo(Category.OTHER_ID);
            assertThat(expense.getMoney()).isEqualTo(stored.getMoney());
            assertThat(expense.getDescription()).isEqualTo("carnicería");
            assertThat(expense.getSpentOn()).isEqualTo(DAY);
            assertThat(expense.getSourceChannel()).isEqualTo(Channel.TELEGRAM);
            assertThat(expense.getOriginalMessage()).isEqualTo("$15.000 carnicería");
            assertThat(expense.getMessageRef()).isEqualTo(stored.getMessageRef());
        });
    }

    @Test
    void doesNotFindAnotherUsersExpenseNorAnUnknownOne() {
        var stored = expense(userId, Category.OTHER_ID, "100", null);
        adapter.save(stored);

        assertThat(adapter.findByIdAndUserId(stored.getId(), UUID.randomUUID())).isEmpty();
        assertThat(adapter.findByIdAndUserId(UUID.randomUUID(), userId)).isEmpty();
    }

    @Test
    void updatesOnlyTheEditableFields() {
        var stored = expense(userId, Category.OTHER_ID, "100", "café");
        adapter.save(stored);
        // now() is the start of the test transaction, so push updated_at back to see it move.
        jdbc.update("UPDATE expense SET updated_at = now() - interval '1 day' WHERE id = ?", stored.getId());
        UUID food = food();
        var expense = adapter.findByIdAndUserId(stored.getId(), userId).orElseThrow();

        expense.changeAmount(new Money(new BigDecimal("250.50"), Currency.getInstance("ARS")));
        expense.changeDescription("medialunas");
        expense.changeCategory(food);
        adapter.update(expense);

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM expense WHERE id = ?", stored.getId());
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("250.50");
        assertThat(row.get("description")).isEqualTo("medialunas");
        assertThat(row.get("category_id")).isEqualTo(food);
        assertThat(((Date) row.get("spent_on")).toLocalDate()).isEqualTo(DAY);
        assertThat(row.get("original_message")).isEqualTo("$15.000 carnicería");
        assertThat(row.get("message_ref")).isEqualTo(stored.getMessageRef());
        assertThat((Boolean) jdbc.queryForObject(
                "SELECT updated_at = now() FROM expense WHERE id = ?", Boolean.class, stored.getId())).isTrue();
    }

    @Test
    void failsToUpdateAnExpenseThatIsNotStored() {
        assertThatThrownBy(() -> adapter.update(expense(userId, Category.OTHER_ID, "100", null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void findsTheRecentExpensesNewestFirstWithTheirCategoryName() {
        UUID food = food();
        var older = storedMinutesAgo(expense(userId, Category.OTHER_ID, "3000", "uber"), 20);
        var newer = storedMinutesAgo(expense(userId, food, "15000", "carnicería"), 5);

        var recent = adapter.findRecent(userId, Channel.TELEGRAM, SINCE);

        assertThat(recent).extracting("id").containsExactly(newer.getId(), older.getId());
        assertThat(recent.getFirst()).satisfies(expense -> {
            assertThat(expense.amount()).isEqualByComparingTo("15000");
            assertThat(expense.currency()).isEqualTo("ARS");
            assertThat(expense.description()).isEqualTo("carnicería");
            assertThat(expense.categoryName()).isEqualTo("Alimentación");
            assertThat(expense.spentOn()).isEqualTo(DAY);
            assertThat(expense.messageRef()).isEqualTo(newer.getMessageRef());
        });
    }

    @Test
    void recentKeepsTheOrderInWhichOneTransactionStoredItsExpenses() {
        // The test runs in one transaction, like the expenses of one message.
        List<String> storedOrder = List.of("nafta", "café", "peaje", "diario", "pan");
        for (String description : storedOrder) {
            adapter.save(expense(userId, Category.OTHER_ID, "1000", description));
        }

        var recent = adapter.findRecent(userId, Channel.TELEGRAM, SINCE);

        assertThat(recent).extracting("description").containsExactlyElementsOf(storedOrder.reversed());
    }

    @Test
    void recentReadsNoMessageRefForAnExpenseStoredBeforeTheColumnExisted() {
        var old = storedMinutesAgo(expense(userId, Category.OTHER_ID, "3000", "uber"), 5);
        jdbc.update("UPDATE expense SET message_ref = NULL WHERE id = ?", old.getId());

        assertThat(adapter.findRecent(userId, Channel.TELEGRAM, SINCE)).singleElement()
                .satisfies(expense -> assertThat(expense.messageRef()).isNull());
        assertThat(adapter.findByIdAndUserId(old.getId(), userId)).hasValueSatisfying(
                expense -> assertThat(expense.getMessageRef()).isNull());
    }

    @Test
    void recentIncludesTheFirstInstantAndNothingBefore() {
        var atTheEdge = storedMinutesAgo(expense(userId, Category.OTHER_ID, "100", "café"), 30);
        storedMinutesAgo(expense(userId, Category.OTHER_ID, "200", "kiosco"), 31);

        assertThat(adapter.findRecent(userId, Channel.TELEGRAM, SINCE)).extracting("id")
                .containsExactly(atTheEdge.getId());
    }

    @Test
    void recentLeavesOutOtherUsersAndOtherChannels() {
        var mine = storedMinutesAgo(expense(userId, Category.OTHER_ID, "100", "café"), 5);
        storedMinutesAgo(expense(anotherUser(), Category.OTHER_ID, "200", "kiosco"), 5);
        storedMinutesAgo(expense(userId, Category.OTHER_ID, "300", "nafta", Channel.WHATSAPP), 5);

        assertThat(adapter.findRecent(userId, Channel.TELEGRAM, SINCE)).extracting("id")
                .containsExactly(mine.getId());
    }

    @Test
    void recentIsEmptyWhenNothingWasStoredInTheWindow() {
        storedMinutesAgo(expense(userId, Category.OTHER_ID, "100", "café"), 60);

        assertThat(adapter.findRecent(userId, Channel.TELEGRAM, SINCE)).isEmpty();
    }

    @Test
    void sumsAndCountsTheExpensesOfEachCategory() {
        spent(userId, food(), "15000.50", DAY);
        spent(userId, food(), "4999.75", DAY.plusDays(1));
        spent(userId, Category.OTHER_ID, "300", DAY);

        assertThat(adapter.sumByCategory(userId, MONTH_START, MONTH_END)).containsExactlyInAnyOrder(
                new CategorySpending(food(), "Alimentación", new BigDecimal("20000.25"), 2),
                new CategorySpending(Category.OTHER_ID, "Otros", new BigDecimal("300.00"), 1));
    }

    @Test
    void sumIncludesBothEndsOfThePeriodAndNothingOutside() {
        spent(userId, food(), "1", MONTH_START.minusDays(1));
        spent(userId, food(), "10", MONTH_START);
        spent(userId, food(), "100", MONTH_END);
        spent(userId, food(), "1000", MONTH_END.plusDays(1));

        assertThat(adapter.sumByCategory(userId, MONTH_START, MONTH_END)).singleElement().satisfies(spending -> {
            assertThat(spending.total()).isEqualByComparingTo("110");
            assertThat(spending.count()).isEqualTo(2);
        });
    }

    @Test
    void sumLeavesOutOtherUsers() {
        spent(userId, food(), "100", DAY);
        spent(anotherUser(), food(), "900", DAY);

        assertThat(adapter.sumByCategory(userId, MONTH_START, MONTH_END)).singleElement()
                .satisfies(spending -> assertThat(spending.total()).isEqualByComparingTo("100"));
    }

    @Test
    void sumIsEmptyWithoutExpensesInThePeriod() {
        spent(userId, food(), "100", MONTH_START.minusDays(1));

        assertThat(adapter.sumByCategory(userId, MONTH_START, MONTH_END)).isEmpty();
    }

    @Test
    void sumsAndCountsPerDayOldestFirst() {
        spent(userId, food(), "100.50", DAY.plusDays(2));
        spent(userId, food(), "200", DAY);
        spent(userId, Category.OTHER_ID, "50", DAY);

        assertThat(adapter.sumByPeriod(userId, MONTH_START, MONTH_END, Granularity.DAY, null)).containsExactly(
                new PeriodSpending(DAY, new BigDecimal("250.00"), 2),
                new PeriodSpending(DAY.plusDays(2), new BigDecimal("100.50"), 1));
    }

    @Test
    void sumsAndCountsPerMonthFromItsFirstDay() {
        LocalDate october31 = LocalDate.of(2026, 10, 31);
        LocalDate december1 = LocalDate.of(2026, 12, 1);
        spent(userId, food(), "1", october31);
        spent(userId, food(), "10", MONTH_START);
        spent(userId, food(), "100", MONTH_END);
        spent(userId, food(), "1000", december1);

        assertThat(adapter.sumByPeriod(userId, october31, december1, Granularity.MONTH, null)).containsExactly(
                new PeriodSpending(LocalDate.of(2026, 10, 1), new BigDecimal("1.00"), 1),
                new PeriodSpending(MONTH_START, new BigDecimal("110.00"), 2),
                new PeriodSpending(december1, new BigDecimal("1000.00"), 1));
    }

    @Test
    void aMonthCutByThePeriodOnlyAddsTheDaysInside() {
        spent(userId, food(), "1", DAY.minusDays(1));
        spent(userId, food(), "10", DAY);

        assertThat(adapter.sumByPeriod(userId, DAY, MONTH_END, Granularity.MONTH, null)).containsExactly(
                new PeriodSpending(MONTH_START, new BigDecimal("10.00"), 1));
    }

    @Test
    void sumPerPeriodLeavesOutOtherUsersAndDaysOutsideThePeriod() {
        spent(userId, food(), "100", DAY);
        spent(userId, food(), "7", MONTH_END.plusDays(1));
        spent(anotherUser(), food(), "900", DAY);

        assertThat(adapter.sumByPeriod(userId, MONTH_START, MONTH_END, Granularity.DAY, null)).containsExactly(
                new PeriodSpending(DAY, new BigDecimal("100.00"), 1));
    }

    @Test
    void sumPerPeriodLeavesOutTheExcludedCategory() {
        spent(userId, food(), "100", DAY);
        spent(userId, Category.OTHER_ID, "450000", DAY);

        assertThat(adapter.sumByPeriod(userId, MONTH_START, MONTH_END, Granularity.DAY, Category.OTHER_ID))
                .containsExactly(new PeriodSpending(DAY, new BigDecimal("100.00"), 1));
    }

    @Test
    void listsTheHistoryByDateAndThenByTheTimeItWasStored() {
        var early = listed(userId, "café", "100", DAY, NOW);
        var late = listed(userId, "nafta", "200", DAY, NOW.plusSeconds(1));
        // Stored last, but dated before: the date decides.
        var backdated = listed(userId, "cine", "400", DAY.minusDays(1), NOW.plusSeconds(60));

        assertThat(ids(adapter.findPage(userId, null, 10))).containsExactly(late, early, backdated);
    }

    @Test
    void listsEveryFieldOfTheExpense() {
        var id = listed(userId, null, "15000.50", DAY, NOW);

        assertThat(adapter.findPage(userId, null, 10)).containsExactly(new ListedExpense(
                new ExpensePage.Item(id, null, food(), "Alimentación", new BigDecimal("15000.50"),
                        "mensaje original", DAY), NOW));
    }

    @Test
    void continuesRightAfterTheCursor() {
        listed(userId, "carnicería", "300", DAY, NOW.plusSeconds(1));
        listed(userId, "nafta", "200", DAY, NOW);
        var coffee = listed(userId, "café", "100", DAY, NOW.minusSeconds(1));
        var cinema = listed(userId, "cine", "400", DAY.minusDays(1), NOW.plusSeconds(60));
        var firstPage = adapter.findPage(userId, null, 2);

        assertThat(ids(adapter.findPage(userId, positionOf(firstPage.getLast()), 2)))
                .containsExactly(coffee, cinema);
    }

    @Test
    void goesOncePerExpenseEvenWhenTheyShareTheDateAndTheTime() {
        // Microseconds, the precision of the column: a cursor that rounded them would repeat or skip expenses.
        var sameInstant = Instant.parse("2026-11-13T15:00:00.123456Z");
        var stored = List.of(
                listed(userId, "uno", "1", DAY, sameInstant),
                listed(userId, "dos", "2", DAY, sameInstant),
                listed(userId, "tres", "3", DAY, sameInstant));

        var visited = new ArrayList<UUID>();
        ExpenseCursor cursor = null;
        // One call per expense and one more that finds nothing: a cursor that does not move cannot loop forever.
        for (int call = 0; call <= stored.size(); call++) {
            var page = adapter.findPage(userId, cursor, 1);
            visited.addAll(ids(page));
            cursor = page.isEmpty() ? cursor : positionOf(page.getLast());
        }

        assertThat(visited).containsExactlyInAnyOrderElementsOf(stored);
        assertThat(adapter.findPage(userId, cursor, 1)).isEmpty();
    }

    @Test
    void anExpenseThatArrivesBetweenPagesDoesNotMoveTheNextOne() {
        listed(userId, "A", "500", DAY, NOW);
        listed(userId, "B", "400", DAY.minusDays(1), NOW);
        var c = listed(userId, "C", "300", DAY.minusDays(2), NOW);
        var d = listed(userId, "D", "200", DAY.minusDays(3), NOW);
        var firstPage = adapter.findPage(userId, null, 2);

        listed(userId, "N", "900", DAY, NOW.plusSeconds(60));

        assertThat(ids(adapter.findPage(userId, positionOf(firstPage.getLast()), 2))).containsExactly(c, d);
    }

    @Test
    void historyLeavesOutOtherUsersBeforeAndAfterACursor() {
        var other = anotherUser();
        var mine = listed(userId, "café", "100", DAY, NOW);
        listed(other, "ajeno", "900", DAY, NOW.plusSeconds(1));
        listed(other, "ajeno", "900", DAY.minusDays(1), NOW);

        var page = adapter.findPage(userId, null, 10);

        assertThat(ids(page)).containsExactly(mine);
        assertThat(adapter.findPage(userId, positionOf(page.getLast()), 10)).isEmpty();
    }

    @Test
    void sumsEachDayOfTheUserIncludingBothEnds() {
        spent(userId, food(), "300", DAY);
        spent(userId, Category.OTHER_ID, "200.50", DAY);
        spent(userId, food(), "400", DAY.minusDays(2));
        spent(userId, food(), "1000", DAY.plusDays(1));
        spent(userId, food(), "1000", DAY.minusDays(3));
        spent(anotherUser(), food(), "1000", DAY);

        assertThat(adapter.sumByDay(userId, DAY.minusDays(2), DAY)).containsExactlyInAnyOrderEntriesOf(Map.of(
                DAY, new BigDecimal("500.50"), DAY.minusDays(2), new BigDecimal("400.00")));
    }
}
