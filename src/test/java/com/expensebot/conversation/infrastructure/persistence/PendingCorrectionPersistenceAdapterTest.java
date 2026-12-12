package com.expensebot.conversation.infrastructure.persistence;

import com.expensebot.accounts.Channel;
import com.expensebot.conversation.domain.PendingCorrection;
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
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Import(PendingCorrectionPersistenceAdapter.class)
@Tag("persistence")
class PendingCorrectionPersistenceAdapterTest {
    private static final Instant EXPIRY = Instant.parse("2026-12-11T12:10:00Z");
    /** The seeded fallback category, always present. */
    private static final UUID OTHER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();
    private static final UUID THIRD = UUID.randomUUID();

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    private PendingCorrectionPersistenceAdapter adapter;
    @Autowired
    private JdbcTemplate jdbc;

    private UUID userId;

    @BeforeEach
    void createTheUser() {
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO user_profile (id, email) VALUES (?, ?)", userId, userId + "@example.com");
    }

    private PendingCorrection amountOnly(String amount, List<UUID> candidateIds) {
        return PendingCorrection.create(userId, Channel.TELEGRAM, new BigDecimal(amount), null, null, candidateIds,
                "1. a · $1\n2. b · $2", EXPIRY);
    }

    @Test
    void findsTheCorrectionAsItWasStored() {
        adapter.save(PendingCorrection.create(userId, Channel.TELEGRAM, new BigDecimal("3500.50"), "yerba mate",
                OTHER_ID, List.of(FIRST, SECOND), "1. yerba amanda · $9.000\n2. yerba playadito · $10.000",
                EXPIRY));

        PendingCorrection found = adapter.find(userId, Channel.TELEGRAM).orElseThrow();

        assertThat(found.getUserId()).isEqualTo(userId);
        assertThat(found.getChannel()).isEqualTo(Channel.TELEGRAM);
        assertThat(found.getAmount()).isEqualByComparingTo("3500.50");
        assertThat(found.getDescription()).isEqualTo("yerba mate");
        assertThat(found.getCategoryId()).isEqualTo(OTHER_ID);
        assertThat(found.getCandidateIds()).containsExactly(FIRST, SECOND);
        assertThat(found.getOptions()).isEqualTo("1. yerba amanda · $9.000\n2. yerba playadito · $10.000");
        assertThat(found.getExpiresAt()).isEqualTo(EXPIRY);
    }

    @Test
    void unchangedValuesComeBackAsNull() {
        adapter.save(amountOnly("3500", List.of(FIRST, SECOND)));

        PendingCorrection found = adapter.find(userId, Channel.TELEGRAM).orElseThrow();

        assertThat(found.getDescription()).isNull();
        assertThat(found.getCategoryId()).isNull();
    }

    @Test
    void keepsTheCandidatesInTheListedOrder() {
        adapter.save(amountOnly("3500", List.of(THIRD, FIRST, SECOND)));

        assertThat(adapter.find(userId, Channel.TELEGRAM).orElseThrow().getCandidateIds())
                .containsExactly(THIRD, FIRST, SECOND);
    }

    @Test
    void aNewCorrectionReplacesTheConversationsPreviousOne() {
        adapter.save(amountOnly("3500", List.of(FIRST, SECOND)));
        adapter.save(amountOnly("700", List.of(SECOND, THIRD)));

        PendingCorrection found = adapter.find(userId, Channel.TELEGRAM).orElseThrow();
        assertThat(found.getAmount()).isEqualByComparingTo("700");
        assertThat(found.getCandidateIds()).containsExactly(SECOND, THIRD);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pending_correction WHERE user_id = ?",
                Integer.class, userId)).isEqualTo(1);
    }

    @Test
    void eachChannelIsItsOwnConversation() {
        adapter.save(amountOnly("3500", List.of(FIRST, SECOND)));

        assertThat(adapter.find(userId, Channel.WHATSAPP)).isEmpty();
        assertThat(adapter.find(UUID.randomUUID(), Channel.TELEGRAM)).isEmpty();
    }

    @Test
    void deletesTheCorrection() {
        adapter.save(amountOnly("3500", List.of(FIRST, SECOND)));

        adapter.delete(userId, Channel.TELEGRAM);

        assertThat(adapter.find(userId, Channel.TELEGRAM)).isEmpty();
    }

    @Test
    void rejectsACategoryThatDoesNotExist() {
        assertThatThrownBy(() -> adapter.save(PendingCorrection.create(userId, Channel.TELEGRAM, null, null,
                UUID.randomUUID(), List.of(FIRST, SECOND), "1. a\n2. b", EXPIRY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
