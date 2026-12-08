package com.expensebot.conversation.infrastructure.persistence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Import(LlmUsagePersistenceAdapter.class)
@Tag("persistence")
class LlmUsagePersistenceAdapterTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    private LlmUsagePersistenceAdapter adapter;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID userId;

    @BeforeEach
    void createTheUser() {
        userId = createUser();
    }

    private UUID createUser() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO user_profile (id, email) VALUES (?, ?)", id, id + "@example.com");
        return id;
    }

    @Test
    void theFirstMessageOfTheDayCountsOneAndEachNextOneAddsOne() {
        assertThat(adapter.increment(userId, TODAY)).isEqualTo(1);
        assertThat(adapter.increment(userId, TODAY)).isEqualTo(2);
        assertThat(adapter.increment(userId, TODAY)).isEqualTo(3);
    }

    @Test
    void aNewDayStartsFromOne() {
        adapter.increment(userId, TODAY);
        adapter.increment(userId, TODAY);

        assertThat(adapter.increment(userId, TODAY.plusDays(1))).isEqualTo(1);
    }

    @Test
    void eachUserHasTheirOwnCount() {
        adapter.increment(userId, TODAY);

        assertThat(adapter.increment(createUser(), TODAY)).isEqualTo(1);
    }

    // Not transactional: each thread needs its own connection and must see the committed user row. With a
    // "read, add one, write" in Java, two threads would read the same value and both counts would be lost.
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void messagesHandledAtOnceAreAllCounted() throws Exception {
        int messages = 20;
        List<Callable<Integer>> increments = new ArrayList<>();
        for (int i = 0; i < messages; i++) {
            increments.add(() -> adapter.increment(userId, TODAY));
        }

        List<Integer> counts = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            for (Future<Integer> count : executor.invokeAll(increments)) {
                counts.add(count.get());
            }
        }

        // Every message got its own count, from 1 to 20, with no repeats.
        assertThat(counts).containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(1, messages).boxed().toList());
    }
}
