package com.expensebot.expenses.application;

import com.expensebot.accounts.Channel;
import com.expensebot.config.ClockConfig;
import com.expensebot.expenses.RegisterExpenseCommand;
import com.expensebot.expenses.RegisterExpenseUseCase;
import com.expensebot.expenses.infrastructure.persistence.CategoryPersistenceAdapter;
import com.expensebot.expenses.infrastructure.persistence.ExpensePersistenceAdapter;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Runs against a real database and without a wrapping test transaction: what these tests check is exactly what the
// service commits or rolls back, and a test-managed transaction would hide it. The service is a Spring bean so that
// its @Transactional proxy is the one under test.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Import({RegisterExpenseService.class, ExpensePersistenceAdapter.class, CategoryPersistenceAdapter.class,
        ClockConfig.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Tag("persistence")
class RegisterExpenseServiceTransactionTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    private RegisterExpenseUseCase registerExpense;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID userId;

    @BeforeEach
    void createTheUser() {
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO user_profile (id, email) VALUES (?, ?)", userId, userId + "@example.com");
    }

    private static RegisterExpenseCommand command(UUID owner, String amount, String description, UUID messageRef) {
        return new RegisterExpenseCommand(owner, new BigDecimal(amount), description, null, null, Channel.TELEGRAM,
                "nafta 5000, café 1500", messageRef);
    }

    private int expensesOf(UUID owner) {
        return jdbc.queryForObject("SELECT count(*) FROM expense WHERE user_id = ?", Integer.class, owner);
    }

    @Test
    void commitsEveryExpenseOfTheMessageWithTheSameRef() {
        UUID ref = UUID.randomUUID();

        registerExpense.execute(List.of(
                command(userId, "5000", "nafta", ref), command(userId, "1500", "café", ref)));

        assertThat(jdbc.queryForList("SELECT message_ref FROM expense WHERE user_id = ?", UUID.class, userId))
                .containsExactly(ref, ref);
    }

    @Test
    void rollsBackTheExpensesAlreadyInsertedWhenALaterOneFailsInTheDatabase() {
        UUID ref = UUID.randomUUID();
        // A user that does not exist passes every rule of the domain and only fails on the foreign key, after the
        // first expense was inserted: the only way to reach the database error this test is about.
        var commands = List.of(command(userId, "5000", "nafta", ref), command(UUID.randomUUID(), "1500", "café", ref));

        assertThatThrownBy(() -> registerExpense.execute(commands))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(expensesOf(userId)).isZero();
    }
}
